package com.urntt.dglab.gametest;

import static com.urntt.dglab.gametest.GameTestSupport.LOGGER;
import static com.urntt.dglab.gametest.GameTestSupport.bindKey;
import static com.urntt.dglab.gametest.GameTestSupport.check;
import static com.urntt.dglab.gametest.GameTestSupport.checkEquals;
import static com.urntt.dglab.gametest.GameTestSupport.clickButton;
import static com.urntt.dglab.gametest.GameTestSupport.configure;
import static com.urntt.dglab.gametest.GameTestSupport.get;
import static com.urntt.dglab.gametest.GameTestSupport.loadSavedConfig;
import static com.urntt.dglab.gametest.GameTestSupport.resetConfig;
import static com.urntt.dglab.gametest.GameTestSupport.setLanguage;
import static com.urntt.dglab.gametest.GameTestSupport.unbindKey;

import com.mojang.blaze3d.platform.InputConstants;
import com.urntt.dglab.DgLabClient;
import com.urntt.dglab.compat.oneconfig.DgLabOneConfig;
import com.urntt.dglab.config.ChannelOption;
import com.urntt.dglab.config.DgLabConfig;
import com.urntt.dglab.config.ToggleSetting;
import com.urntt.dglab.protocol.Channel;
import com.urntt.dglab.screen.PairingScreen;
import com.urntt.dglab.screen.WaveformScreen;
import com.urntt.dglab.server.PairingServer;
import com.urntt.dglab.waveform.WaveformPreset;
import com.urntt.dglab.waveform.WaveformSlot;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.Screen;
import org.polyfrost.oneconfig.api.config.v1.Config;
import org.polyfrost.oneconfig.api.config.v1.ConfigManager;
import org.polyfrost.oneconfig.api.config.v1.Node;
import org.polyfrost.oneconfig.api.config.v1.Property;
import org.polyfrost.oneconfig.api.config.v1.Tree;
import org.polyfrost.oneconfig.api.config.v1.backend.Backend;
import org.polyfrost.oneconfig.api.ui.v1.OneConfigUI;
import org.polyfrost.oneconfig.api.ui.v1.page.OneConfigDestination;
import org.polyfrost.oneconfig.api.ui.v1.page.OneConfigPages;

/**
 * The OneConfig checks of {@link DgLabOneConfigGameTest}. Each change is made on one side, OneConfig or the mod,
 * and looked for on the other.
 */
@SuppressWarnings({"UnstableApiUsage", "unchecked"})
final class OneConfigChecks {
	/** A port nothing else in the tests uses. */
	private static final int OTHER_PORT = 12345;
	private static final int SCREENSHOT_GUI_SCALE = 2;
	/** The key that opens OneConfig unless the player changes it. */
	private static final String ONECONFIG_KEY = "key.keyboard.right.shift";
	private static final int ONECONFIG_KEY_HOLD_TICKS = 3;
	/** Ticks to give OneConfig to save after its screen closed, if it were to save the tree. */
	private static final int SAVE_WAIT_TICKS = 40;
	/**
	 * The share of a screenshot of OneConfig's mod list that the name bar of the mod's card covers at least. The bar
	 * covers about 0.6%.
	 */
	private static final double CARD_MIN_SHARE = 0.003;
	/** The metadata OneConfig's {@code @MasterToggle} adds; its API has no constant for it. */
	private static final String MASTER_TOGGLE_METADATA = "masterToggle";
	/** Ticks a click on the mod's card may take to reach the master switch. */
	private static final int CLICK_WAIT_TICKS = 20;

	private OneConfigChecks() {
	}

	static void run(final ClientGameTestContext context) {
		resetConfig(context);
		Tree tree = context.computeOnClient(client -> ConfigManager.active().get(DgLabOneConfig.ID));
		check(tree != null, "OneConfig has no tree " + DgLabOneConfig.ID);
		checkStorage(context, tree);
		checkWritesFromOneConfig(context, tree);
		checkWritesFromTheMod(context, tree);
		checkDefaults(context, tree);
		checkListenPort(context, tree);
		checkNoMarkedSwitch(tree);
		takeScreenshots(context, tree);
		// Closing OneConfig's screen and leaving the world are when OneConfig saves its trees.
		context.waitTicks(SAVE_WAIT_TICKS);
		checkNoStoredCopy(context, "after its screen was closed");
		resetConfig(context);
	}

	/** OneConfig shows the settings but keeps no copy of them. */
	private static void checkStorage(final ClientGameTestContext context, final Tree tree) {
		checkEquals(Boolean.TRUE, tree.getMetadata(Backend.UI_ONLY_METADATA), "UI-only marker of the tree");
		List<String> names = new ArrayList<>();
		tree.map.values().forEach(node -> names.add(node.getID()));
		LOGGER.info("OneConfig options: {}", names);
		// Every switch and every slider of the strength settings, one choice per waveform slot, two buttons, and the
		// rest by name: the ports, the address, the multiplier, the HUD position, and the two-player settings.
		int expected = ToggleSetting.values().length + ChannelOption.values().length * Channel.values().length
				+ WaveformSlot.values().length + 2 + List.of("listen_port", "qr_address", "qr_port", "output_multiplier", "hud_x", "hud_y",
						"second_player", "quit_strength").size();
		checkEquals(expected, names.size(), "number of entries in OneConfig");
		checkNoStoredCopy(context, "before its screen was opened");
	}

	/** No file named after the tree exists anywhere in OneConfig's folder. */
	private static void checkNoStoredCopy(final ClientGameTestContext context, final String when) {
		Path folder = context.computeOnClient(client -> ConfigManager.active().getFolder());
		try (Stream<Path> files = Files.exists(folder) ? Files.walk(folder) : Stream.empty()) {
			List<Path> copies = files.filter(path -> path.getFileName().toString().equals(DgLabOneConfig.ID)).toList();
			check(copies.isEmpty(), "OneConfig must not store the settings " + when + ", found " + copies);
		} catch (IOException e) {
			throw new AssertionError(e);
		}
		LOGGER.info("OneConfig stored no copy of the settings {}", when);
	}

	/** A change made in OneConfig reaches the mod and its file right away. */
	private static void checkWritesFromOneConfig(final ClientGameTestContext context, final Tree tree) {
		set(context, tree, "hud_limit", Boolean.TRUE);
		check(loadSavedConfig().get(ToggleSetting.HUD_LIMIT), "a switch set in OneConfig must be saved");

		set(context, tree, "output_multiplier", 250.0F);
		checkEquals(250, loadSavedConfig().outputMultiplier(), "output multiplier set in OneConfig");

		// Times are shown in seconds and stored in ticks.
		set(context, tree, "hold_ticks_a", 1.5F);
		checkEquals(30.0, loadSavedConfig().value(Channel.A, ChannelOption.HOLD_TICKS), "hold time set in OneConfig");
		set(context, tree, "strength_per_damage_b", 4.2F);
		checkEquals(4.2, loadSavedConfig().value(Channel.B, ChannelOption.STRENGTH_PER_DAMAGE), "strength per damage set in OneConfig");

		set(context, tree, WaveformSlot.A_DAMAGE.id(), WaveformPreset.STAIRS.ordinal());
		checkEquals(WaveformPreset.STAIRS, loadSavedConfig().waveformPreset(WaveformSlot.A_DAMAGE).orElse(null), "preset chosen in OneConfig");
		set(context, tree, WaveformSlot.A_DAMAGE.id(), WaveformPreset.values().length);
		check(loadSavedConfig().waveformPreset(WaveformSlot.A_DAMAGE).isEmpty(), "the last choice in OneConfig is the custom waveform");

		set(context, tree, "second_player", "Alex");
		checkEquals("Alex", loadSavedConfig().secondPlayer(), "second player set in OneConfig");

		set(context, tree, "qr_address", "192.168.1.9");
		checkEquals("192.168.1.9", loadSavedConfig().qrAddress(), "QR address set in OneConfig");
		set(context, tree, "qr_address", "not a host!");
		checkEquals("192.168.1.9", loadSavedConfig().qrAddress(), "QR address after an invalid entry");
		set(context, tree, "qr_address", "");
		checkEquals(DgLabConfig.QR_ADDRESS_AUTOMATIC, loadSavedConfig().qrAddress(), "QR address after clearing it");
		set(context, tree, "qr_port", 23456);
		checkEquals(23456, loadSavedConfig().qrPort(), "QR port set in OneConfig");

		check("my-pc.example.com".matches(DgLabOneConfig.HOST_PATTERN), "the address field must accept host names");
		check("10.0.0.2".matches(DgLabOneConfig.HOST_PATTERN), "the address field must accept IPv4 addresses");
		check("fe80::1".matches(DgLabOneConfig.HOST_PATTERN), "the address field must accept IPv6 addresses");
		check(!"not a host!".matches(DgLabOneConfig.HOST_PATTERN), "the address field must reject spaces and symbols");
		check(!"Alex Smith".matches(DgLabOneConfig.PLAYER_NAME_PATTERN), "the player field must reject spaces");
		resetConfig(context);
	}

	/**
	 * A change made on the mod's side reaches OneConfig at once: the option reports the new value, and the callbacks
	 * OneConfig's widgets listen with run.
	 */
	private static void checkWritesFromTheMod(final ClientGameTestContext context, final Tree tree) {
		Property<Boolean> hudLimit = (Property<Boolean>) tree.getProp("hud_limit");
		Property<Float> multiplier = (Property<Float>) tree.getProp("output_multiplier");
		Property<Float> hudX = (Property<Float>) tree.getProp("hud_x");
		List<Object> seen = new ArrayList<>();
		Predicate<Boolean> hudLimitListener = value -> {
			seen.add(value);
			return false;
		};
		Predicate<Float> multiplierListener = value -> {
			seen.add(value);
			return false;
		};
		Predicate<Float> hudXListener = value -> {
			seen.add(value);
			return false;
		};
		context.runOnClient(client -> {
			hudLimit.addCallback(hudLimitListener);
			multiplier.addCallback(multiplierListener);
			hudX.addCallback(hudXListener);
		});
		try {
			// The game only handles key bindings and commands in a world.
			try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
				singleplayer.getConnection().waitForChunksRender();

				// The mod's key binding.
				Boolean flipped = context.computeOnClient(client -> !DgLabClient.config().get(ToggleSetting.HUD_LIMIT));
				KeyMapping key = bindKey(context, ToggleSetting.HUD_LIMIT.keyName());
				context.getInput().pressKey(key);
				context.waitTicks(2);
				unbindKey(context, key);
				checkEquals(flipped, context.computeOnClient(client -> hudLimit.get()), "switch in OneConfig after the key binding");
				check(seen.contains(flipped), "OneConfig's switch must be told about the key binding, saw " + seen);

				// The mod's command.
				seen.clear();
				context.runOnClient(client -> client.player.connection.sendCommand("dglab multiplier 50"));
				context.waitFor(client -> DgLabClient.config().outputMultiplier() == 50);
				checkEquals(50.0F, context.computeOnClient(client -> multiplier.get()), "multiplier in OneConfig after the command");
				check(seen.contains(50.0F), "OneConfig's slider must be told about the command, saw " + seen);
			}

			// The mod's own screens call the same setters.
			seen.clear();
			configure(context, config -> config.setHudX(40));
			checkEquals(40.0F, context.computeOnClient(client -> hudX.get()), "HUD position in OneConfig after the mod's screen");
			check(seen.contains(40.0F), "OneConfig's slider must be told about the mod's screen, saw " + seen);
		} finally {
			context.runOnClient(client -> {
				hudLimit.removeCallback(hudLimitListener);
				multiplier.removeCallback(multiplierListener);
				hudX.removeCallback(hudXListener);
			});
		}
		resetConfig(context);
	}

	/** OneConfig's reset restores the mod's defaults, not the values the settings had when the game started. */
	private static void checkDefaults(final ClientGameTestContext context, final Tree tree) {
		for (ToggleSetting setting : ToggleSetting.values()) {
			checkEquals(setting.defaultValue(), tree.getProp(setting.id()).getMetadata("default"), "default of " + setting.id() + " in OneConfig");
		}
		configure(context, config -> {
			config.set(ToggleSetting.HUD, false);
			config.setOutputMultiplier(700);
			config.setValue(Channel.B, ChannelOption.DECAY_STEP, 9);
			config.setWaveformPreset(WaveformSlot.B_RECOVERY, WaveformPreset.FLUTTER);
		});
		context.runOnClient(client -> Config.restoreCapturedDefaults(tree));
		DgLabConfig saved = loadSavedConfig();
		check(saved.get(ToggleSetting.HUD), "switch after OneConfig's reset");
		checkEquals(DgLabConfig.DEFAULT_OUTPUT_MULTIPLIER, saved.outputMultiplier(), "output multiplier after OneConfig's reset");
		checkEquals(ChannelOption.DECAY_STEP.defaultValue(), saved.value(Channel.B, ChannelOption.DECAY_STEP), "decay step after OneConfig's reset");
		checkEquals(WaveformSlot.B_RECOVERY.defaultPreset(), saved.waveformPreset(WaveformSlot.B_RECOVERY).orElse(null),
				"preset after OneConfig's reset");
		resetConfig(context);
	}

	/** The listen port moves only once typing has stopped, so the server is not restarted for every digit. */
	private static void checkListenPort(final ClientGameTestContext context, final Tree tree) {
		int original = context.computeOnClient(client -> DgLabClient.config().listenPort());
		for (int port : List.of(1, 12, 123, 1234, OTHER_PORT)) {
			set(context, tree, "listen_port", port);
		}
		checkEquals(OTHER_PORT, context.computeOnClient(client -> tree.getProp("listen_port").get()), "listen port shown while typing");
		context.waitTicks(DgLabOneConfig.LISTEN_PORT_SETTLE_TICKS / 2);
		checkEquals(original, context.computeOnClient(client -> DgLabClient.config().listenPort()), "listen port while typing");
		checkEquals(original, context.computeOnClient(client -> DgLabClient.controller().server().port()), "server port while typing");
		context.waitFor(client -> DgLabClient.config().listenPort() == OTHER_PORT);
		context.waitFor(client -> DgLabClient.controller().server().port() == OTHER_PORT
				&& DgLabClient.controller().server().state() == PairingServer.State.LISTENING);
		LOGGER.info("The connection server moved to port {} once typing stopped", OTHER_PORT);
		checkEquals(OTHER_PORT, loadSavedConfig().listenPort(), "saved listen port");

		set(context, tree, "listen_port", original);
		context.waitFor(client -> DgLabClient.controller().server().port() == original
				&& DgLabClient.controller().server().state() == PairingServer.State.LISTENING);
	}

	/**
	 * No option carries the metadata of OneConfig's {@code @MasterToggle}. While a switch marked that way is off,
	 * OneConfig locks every setting on the mod's page, and the connection and pairing settings must stay available
	 * while the output is off. The card finds the master switch by its name instead ({@link #checkModCard}).
	 */
	private static void checkNoMarkedSwitch(final Tree tree) {
		List<String> marked = tree.map.values().stream()
				.filter(node -> Boolean.TRUE.equals(node.getMetadata(MASTER_TOGGLE_METADATA)))
				.map(Node::getID)
				.toList();
		checkEquals(List.of(), marked, "options marked as OneConfig's master switch");
		checkEquals("enabled", ToggleSetting.ENABLED.id(), "ID of the master switch, which is the name OneConfig looks for");
	}

	/**
	 * Opens OneConfig in a world with its default key, as a player would, and takes screenshots of its mod list and
	 * of the mod's page in both languages. On the mod list, it checks the switch on the mod's card; on the mod's
	 * page, the buttons that open the mod's own screens. OneConfig's key is a key binding of the game, which only
	 * works in a world.
	 */
	private static void takeScreenshots(final ClientGameTestContext context, final Tree tree) {
		context.runOnClient(client -> {
			client.options.guiScale().set(SCREENSHOT_GUI_SCALE);
			client.resizeGui();
		});
		try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
			singleplayer.getConnection().waitForChunksRender();
			for (String language : List.of("en_us", "zh_cn")) {
				setLanguage(context, language);
				Path modList = openModList(context, "oneconfig-" + language + "-mods");
				if (language.equals("en_us")) {
					checkModCard(context, modList);
				}
				// What OneConfig calls the mod ID of a page is the ID of its tree.
				context.runOnClient(client -> OneConfigUI.open(new OneConfigDestination.ModConfig(OneConfigPages.modConfig(DgLabOneConfig.ID))));
				context.waitTicks(20);
				context.takeScreenshot("oneconfig-" + language + "-dglab");
				checkButtons(context, tree);
				context.setScreen(() -> null);
			}
		}
		setLanguage(context, "en_us");
	}

	/** Opens OneConfig's mod list with its key, in game with no screen open, and takes a screenshot of it. */
	private static Path openModList(final ClientGameTestContext context, final String screenshot) {
		context.setScreen(() -> null);
		// OneConfig looks at the held keys once per tick, so the key is held for longer than one.
		InputConstants.Key key = InputConstants.getKey(ONECONFIG_KEY);
		context.getInput().holdKey(key);
		context.waitTicks(ONECONFIG_KEY_HOLD_TICKS);
		context.getInput().releaseKey(key);
		context.waitFor(client -> client.gui.screen() != null);
		LOGGER.info("{} opened {}", ONECONFIG_KEY, context.computeOnClient(client -> client.gui.screen().getClass().getName()));
		context.getInput().setCursorPos(0, 0);
		context.waitTicks(20);
		return context.takeScreenshot(screenshot);
	}

	/**
	 * The switch on the mod's card is the master switch: it shows its state, and clicking it flips it. OneConfig
	 * makes the tree's option named {@code enabled} the card's switch. Its screen has no API to ask, so this compares
	 * the mod list with the master switch on, {@code switchedOn}, and off: the pixels that are OneConfig's blue in
	 * the first and its grey in the second are the card's name bar, which is the switch. Only the largest connected
	 * region of them counts, because the blinking text cursor in OneConfig's filter box can be blue in one screenshot
	 * and not in the other. The check then clicks the middle of the bar with the real mouse. This depends on how
	 * OneConfig draws its cards; if it fails after an update of OneConfig, look at the screenshots first.
	 */
	private static void checkModCard(final ClientGameTestContext context, final Path switchedOn) {
		check(get(context, ToggleSetting.ENABLED), "the master switch must be on for the first screenshot");
		context.setScreen(() -> null);
		configure(context, config -> config.set(ToggleSetting.ENABLED, false));
		Path switchedOff = openModList(context, "oneconfig-en_us-mods-off");
		configure(context, config -> config.set(ToggleSetting.ENABLED, true));
		try {
			BufferedImage on = ImageIO.read(switchedOn.toFile());
			BufferedImage off = ImageIO.read(switchedOff.toFile());
			checkEquals(on.getWidth() + "x" + on.getHeight(), off.getWidth() + "x" + off.getHeight(), "size of the screenshots of the mod list");
			int width = on.getWidth();
			int height = on.getHeight();
			boolean[] changed = new boolean[width * height];
			int count = 0;
			for (int y = 0; y < height; y++) {
				for (int x = 0; x < width; x++) {
					if (isOneConfigBlue(on.getRGB(x, y)) && isOneConfigGrey(off.getRGB(x, y))) {
						changed[y * width + x] = true;
						count++;
					}
				}
			}
			Region bar = largestRegion(changed, width, height);
			double share = bar.size() / (double) (width * height);
			LOGGER.info("{} pixels of the mod list turned from OneConfig's blue to its grey with the master switch; the largest region of them, {} pixels ({}% of the screenshot), lies within x {}..{}, y {}..{}",
					count, bar.size(), String.format(Locale.ROOT, "%.2f", share * 100), bar.left(), bar.right(), bar.top(), bar.bottom());
			check(share >= CARD_MIN_SHARE, "the switch on the mod's card in OneConfig must follow the master switch: only "
					+ bar.size() + " pixels together changed from blue to grey between " + switchedOn.getFileName() + " and " + switchedOff.getFileName());
			// Screenshots have the window's size, so their pixels are the cursor's coordinates.
			clickModCard(context, (bar.left() + bar.right()) / 2.0, (bar.top() + bar.bottom()) / 2.0);
		} catch (IOException e) {
			throw new AssertionError(e);
		}
	}

	/** The size and bounds of a connected region of pixels in a screenshot. */
	private record Region(int size, int left, int top, int right, int bottom) {
	}

	/** Finds the largest region of marked pixels that touch each other at their edges. */
	private static Region largestRegion(final boolean[] marked, final int width, final int height) {
		Region largest = new Region(0, -1, -1, -1, -1);
		boolean[] seen = new boolean[marked.length];
		ArrayDeque<Integer> queue = new ArrayDeque<>();
		for (int start = 0; start < marked.length; start++) {
			if (!marked[start] || seen[start]) {
				continue;
			}
			int size = 0;
			int left = Integer.MAX_VALUE;
			int top = Integer.MAX_VALUE;
			int right = -1;
			int bottom = -1;
			seen[start] = true;
			queue.add(start);
			while (!queue.isEmpty()) {
				int pixel = queue.poll();
				int x = pixel % width;
				int y = pixel / width;
				size++;
				left = Math.min(left, x);
				top = Math.min(top, y);
				right = Math.max(right, x);
				bottom = Math.max(bottom, y);
				int[] neighbours = {
						x > 0 ? pixel - 1 : -1, x < width - 1 ? pixel + 1 : -1,
						y > 0 ? pixel - width : -1, y < height - 1 ? pixel + width : -1};
				for (int neighbour : neighbours) {
					if (neighbour >= 0 && marked[neighbour] && !seen[neighbour]) {
						seen[neighbour] = true;
						queue.add(neighbour);
					}
				}
			}
			if (size > largest.size()) {
				largest = new Region(size, left, top, right, bottom);
			}
		}
		return largest;
	}

	/** Clicks the switch on the mod's card twice, and checks that the master switch goes off and back on. */
	private static void clickModCard(final ClientGameTestContext context, final double x, final double y) {
		openModList(context, "oneconfig-en_us-mods-before-click");
		for (boolean expected : List.of(false, true)) {
			context.getInput().setCursorPos(x, y);
			context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
			for (int tick = 0; tick < CLICK_WAIT_TICKS && get(context, ToggleSetting.ENABLED) != expected; tick++) {
				context.waitTicks(1);
			}
			checkEquals(expected, get(context, ToggleSetting.ENABLED), "master switch after clicking the switch on the mod's card");
			checkEquals(expected, loadSavedConfig().get(ToggleSetting.ENABLED), "saved master switch after clicking the switch on the mod's card");
		}
		context.getInput().setCursorPos(0, 0);
		LOGGER.info("Clicking the switch on the mod's card at ({}, {}) turned the master switch off and on again", x, y);
		context.setScreen(() -> null);
	}

	private static boolean isOneConfigBlue(final int rgb) {
		int red = rgb >> 16 & 0xFF;
		int blue = rgb & 0xFF;
		return blue > 200 && blue - red > 150;
	}

	private static boolean isOneConfigGrey(final int rgb) {
		int red = rgb >> 16 & 0xFF;
		int blue = rgb & 0xFF;
		return Math.abs(blue - red) < 40 && blue < 120;
	}

	/** Each button opens one of the mod's own screens, and "Done" there returns to OneConfig. */
	private static void checkButtons(final ClientGameTestContext context, final Tree tree) {
		Screen oneConfig = context.computeOnClient(client -> client.gui.screen());
		check(oneConfig != null, "OneConfig is not open");
		for (Map.Entry<String, Class<? extends Screen>> button : Map.of("pair", PairingScreen.class,
				"edit_waveforms", WaveformScreen.class).entrySet()) {
			Node node = tree.getProp(button.getKey());
			check(node != null, "OneConfig has no button " + button.getKey());
			Runnable action = (Runnable) node.getMetadata("runnable");
			check(action != null, "button " + button.getKey() + " does nothing");
			context.runOnClient(client -> action.run());
			context.waitFor(client -> button.getValue().isInstance(client.gui.screen()));
			clickButton(context, "gui.done");
			context.waitFor(client -> client.gui.screen() == oneConfig);
		}
		LOGGER.info("OneConfig's buttons open the mod's screens and return to {}", oneConfig.getClass().getName());
	}

	private static <T> void set(final ClientGameTestContext context, final Tree tree, final String id, final T value) {
		Node node = tree.getProp(id);
		check(node != null, "OneConfig has no option " + id);
		context.runOnClient(client -> ((Property<T>) node).set(value));
	}
}

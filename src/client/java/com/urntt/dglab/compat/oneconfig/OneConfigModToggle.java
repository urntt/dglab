package com.urntt.dglab.compat.oneconfig;

import com.urntt.dglab.DgLabClient;
import com.urntt.dglab.config.ToggleSetting;
import org.polyfrost.oneconfig.api.toggle.v1.ModToggle;

/**
 * The master switch, {@link ToggleSetting#ENABLED}, offered through OneConfig's {@code oneconfig:toggle} entrypoint.
 * OneConfig 1.11.2 registers it under the mod ID, but looks up the switch on the mod's card by the tree's ID, so the
 * card uses the tree's {@code enabled} option, which is the same master switch, instead.
 */
public final class OneConfigModToggle implements ModToggle {
	@Override
	public boolean isEnabled() {
		return DgLabClient.config().get(ToggleSetting.ENABLED);
	}

	@Override
	public void setEnabled(final boolean enabled) {
		DgLabClient.config().set(ToggleSetting.ENABLED, enabled);
	}
}

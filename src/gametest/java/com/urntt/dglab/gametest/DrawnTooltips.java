package com.urntt.dglab.gametest;

import org.jspecify.annotations.Nullable;

/**
 * Remembers the last tooltip the game drew, where vanilla placed it, as {@code GuiGraphicsExtractorMixin} reports it.
 * The tests use it to check that a tooltip appeared and that it fits on the screen.
 */
public final class DrawnTooltips {
	/** The space vanilla leaves around a tooltip's text inside its frame, on every side. */
	private static final int PADDING = 3;

	private static volatile @Nullable Tooltip last;

	private DrawnTooltips() {
	}

	/**
	 * A tooltip as drawn: its frame in GUI coordinates, its number of lines, and the size of the screen.
	 */
	public record Tooltip(int left, int top, int right, int bottom, int lines, int screenWidth, int screenHeight) {
		/** Whether the whole frame is on the screen. */
		public boolean fits() {
			return this.left >= 0 && this.top >= 0 && this.right <= this.screenWidth && this.bottom <= this.screenHeight;
		}
	}

	/**
	 * Records a tooltip whose text vanilla placed at ({@code x}, {@code y}).
	 */
	public static void record(final int x, final int y, final int textWidth, final int textHeight, final int lines,
			final int screenWidth, final int screenHeight) {
		last = new Tooltip(x - PADDING, y - PADDING, x + textWidth + PADDING, y + textHeight + PADDING, lines,
				screenWidth, screenHeight);
	}

	public static void clear() {
		last = null;
	}

	public static @Nullable Tooltip last() {
		return last;
	}
}

package com.onatarslan.deeptodo.common;

public final class Text {

	private Text() {
	}

	public static String required(String value, int maxLength, String field) {
		if (value == null) {
			throw new IllegalArgumentException(field + " must not be null");
		}
		String stripped = value.strip();
		int length = codePoints(stripped);
		if (length == 0 || length > maxLength) {
			throw new IllegalArgumentException(field + " must be 1-" + maxLength + " characters after trimming");
		}
		return stripped;
	}

	public static String optional(String value, int maxLength, String field) {
		if (value == null) {
			return null;
		}
		String stripped = value.strip();
		if (stripped.isEmpty()) {
			return null;
		}
		if (codePoints(stripped) > maxLength) {
			throw new IllegalArgumentException(field + " must be at most " + maxLength + " characters");
		}
		return stripped;
	}

	private static int codePoints(String value) {
		return value.codePointCount(0, value.length());
	}

}

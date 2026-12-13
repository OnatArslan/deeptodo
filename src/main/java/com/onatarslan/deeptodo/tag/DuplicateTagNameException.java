package com.onatarslan.deeptodo.tag;

public class DuplicateTagNameException extends RuntimeException {

	public DuplicateTagNameException(String name) {
		super("A tag named '" + name + "' already exists in this workspace");
	}

}

package com.onatarslan.deeptodo.common;

import java.util.UUID;

public class ResourceNotFoundException extends RuntimeException {

	public ResourceNotFoundException(String resource, UUID id) {
		super(resource + " " + id + " not found");
	}

}

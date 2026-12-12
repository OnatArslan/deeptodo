package com.onatarslan.deeptodo.todo;

import java.util.UUID;

public class TodoVersionConflictException extends RuntimeException {

	public TodoVersionConflictException(UUID todoId, long expectedVersion, long actualVersion) {
		super("Todo " + todoId + " is at version " + actualVersion + ", not " + expectedVersion);
	}

}

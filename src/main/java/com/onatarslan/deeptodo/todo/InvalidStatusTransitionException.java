package com.onatarslan.deeptodo.todo;

import java.util.UUID;

public class InvalidStatusTransitionException extends RuntimeException {

	public InvalidStatusTransitionException(UUID todoId, TodoStatus from, TodoStatus to) {
		super("Todo " + todoId + " cannot move from " + from + " to " + to);
	}

}

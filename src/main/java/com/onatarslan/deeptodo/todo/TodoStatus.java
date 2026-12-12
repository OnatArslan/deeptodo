package com.onatarslan.deeptodo.todo;

import java.util.EnumSet;
import java.util.Set;

public enum TodoStatus {
	TODO,
	IN_PROGRESS,
	DONE,
	CANCELLED;

	public boolean canTransitionTo(TodoStatus target) {
		Set<TodoStatus> allowed = switch (this) {
			case TODO -> EnumSet.of(IN_PROGRESS, DONE, CANCELLED);
			case IN_PROGRESS -> EnumSet.of(TODO, DONE, CANCELLED);
			case DONE -> EnumSet.of(TODO, IN_PROGRESS);
			case CANCELLED -> EnumSet.of(TODO);
		};
		return allowed.contains(target);
	}

}

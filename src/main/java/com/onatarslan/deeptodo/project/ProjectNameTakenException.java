package com.onatarslan.deeptodo.project;

import java.util.UUID;

import com.onatarslan.deeptodo.common.ConflictException;

public class ProjectNameTakenException extends ConflictException {

	public ProjectNameTakenException(UUID workspaceId, String name) {
		super("Project name '" + name + "' is already taken in workspace " + workspaceId);
	}

}

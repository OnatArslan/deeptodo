package com.onatarslan.deeptodo.workspace;

import java.util.UUID;

import com.onatarslan.deeptodo.common.ConflictException;

public class WorkspaceArchivedException extends ConflictException {

	public WorkspaceArchivedException(UUID workspaceId) {
		super("Workspace " + workspaceId + " is archived and read-only");
	}

}

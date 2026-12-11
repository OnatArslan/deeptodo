package com.onatarslan.deeptodo.workspace;

import java.util.UUID;

public class WorkspaceArchivedException extends RuntimeException {

	public WorkspaceArchivedException(UUID workspaceId) {
		super("Workspace " + workspaceId + " is archived and read-only");
	}

}

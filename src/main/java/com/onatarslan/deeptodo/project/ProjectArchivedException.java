package com.onatarslan.deeptodo.project;

import java.util.UUID;

import com.onatarslan.deeptodo.common.ConflictException;

public class ProjectArchivedException extends ConflictException {

	public ProjectArchivedException(UUID projectId) {
		super("Project " + projectId + " is archived and read-only");
	}

}

package com.onatarslan.deeptodo.workspace;

import com.onatarslan.deeptodo.common.AuditedEntity;
import com.onatarslan.deeptodo.common.Text;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

@Entity
@Table(name = "workspaces")
public class Workspace extends AuditedEntity {

	public static final int NAME_MAX_LENGTH = 120;

	@Column(nullable = false, length = NAME_MAX_LENGTH)
	private String name;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private WorkspaceStatus status;

	protected Workspace() {
	}

	public Workspace(String name) {
		this.name = normalizeName(name);
		this.status = WorkspaceStatus.ACTIVE;
	}

	public void rename(String newName) {
		ensureActive();
		this.name = normalizeName(newName);
	}

	public void archive() {
		if (isArchived()) {
			return;
		}
		this.status = WorkspaceStatus.ARCHIVED;
	}

	public boolean isArchived() {
		return status == WorkspaceStatus.ARCHIVED;
	}

	public void ensureActive() {
		if (isArchived()) {
			throw new WorkspaceArchivedException(getId());
		}
	}

	private static String normalizeName(String name) {
		return Text.required(name, NAME_MAX_LENGTH, "Workspace name");
	}

	public String getName() {
		return name;
	}

	public WorkspaceStatus getStatus() {
		return status;
	}

}

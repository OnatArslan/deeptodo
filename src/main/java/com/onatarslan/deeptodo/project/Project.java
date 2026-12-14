package com.onatarslan.deeptodo.project;

import com.onatarslan.deeptodo.common.AuditedEntity;
import com.onatarslan.deeptodo.common.Text;
import com.onatarslan.deeptodo.workspace.Workspace;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "projects")
public class Project extends AuditedEntity {

	public static final int NAME_MAX_LENGTH = 120;

	public static final int DESCRIPTION_MAX_LENGTH = 1000;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "workspace_id", nullable = false, updatable = false)
	private Workspace workspace;

	@Column(nullable = false, length = NAME_MAX_LENGTH)
	private String name;

	@Column(length = DESCRIPTION_MAX_LENGTH)
	private String description;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private ProjectStatus status;

	protected Project() {
	}

	public Project(Workspace workspace, String name, String description) {
		this.workspace = workspace;
		this.name = normalizeName(name);
		this.description = normalizeDescription(description);
		this.status = ProjectStatus.ACTIVE;
	}

	public void rename(String newName) {
		ensureActive();
		this.name = normalizeName(newName);
	}

	public void changeDescription(String newDescription) {
		ensureActive();
		this.description = normalizeDescription(newDescription);
	}

	public void archive() {
		if (isArchived()) {
			return;
		}
		this.status = ProjectStatus.ARCHIVED;
	}

	public boolean isArchived() {
		return status == ProjectStatus.ARCHIVED;
	}

	public void ensureActive() {
		if (isArchived()) {
			throw new ProjectArchivedException(getId());
		}
	}

	static String normalizeName(String name) {
		return Text.required(name, NAME_MAX_LENGTH, "Project name");
	}

	private static String normalizeDescription(String description) {
		return Text.optional(description, DESCRIPTION_MAX_LENGTH, "Project description");
	}

	public Workspace getWorkspace() {
		return workspace;
	}

	public String getName() {
		return name;
	}

	public String getDescription() {
		return description;
	}

	public ProjectStatus getStatus() {
		return status;
	}

}

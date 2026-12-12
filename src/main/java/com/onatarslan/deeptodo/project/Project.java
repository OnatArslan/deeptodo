package com.onatarslan.deeptodo.project;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import com.onatarslan.deeptodo.workspace.Workspace;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.UuidGenerator;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

@Entity
@Table(name = "projects")
@EntityListeners(AuditingEntityListener.class)
public class Project {

	static final int NAME_MAX_LENGTH = 120;

	static final int DESCRIPTION_MAX_LENGTH = 1000;

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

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

	@CreatedDate
	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	@LastModifiedDate
	@Column(nullable = false)
	private Instant updatedAt;

	protected Project() {
	}

	public Project(Workspace workspace, String name, String description) {
		this.workspace = Objects.requireNonNull(workspace, "Project workspace must not be null");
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
		this.status = ProjectStatus.ARCHIVED;
	}

	public boolean isArchived() {
		return status == ProjectStatus.ARCHIVED;
	}

	public void ensureActive() {
		if (isArchived()) {
			throw new ProjectArchivedException(id);
		}
	}

	static String normalizeName(String name) {
		if (name == null) {
			throw new IllegalArgumentException("Project name must not be null");
		}
		String stripped = name.strip();
		if (stripped.isEmpty() || stripped.length() > NAME_MAX_LENGTH) {
			throw new IllegalArgumentException("Project name must be 1-" + NAME_MAX_LENGTH + " characters after trimming");
		}
		return stripped;
	}

	private static String normalizeDescription(String description) {
		if (description == null || description.isBlank()) {
			return null;
		}
		String stripped = description.strip();
		if (stripped.length() > DESCRIPTION_MAX_LENGTH) {
			throw new IllegalArgumentException("Project description must be at most " + DESCRIPTION_MAX_LENGTH + " characters");
		}
		return stripped;
	}

	public UUID getId() {
		return id;
	}

	public UUID getWorkspaceId() {
		return workspace.getId();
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

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}

}

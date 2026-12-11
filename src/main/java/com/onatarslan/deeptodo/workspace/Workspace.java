package com.onatarslan.deeptodo.workspace;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.UuidGenerator;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

@Entity
@Table(name = "workspaces")
@EntityListeners(AuditingEntityListener.class)
public class Workspace {

	static final int NAME_MAX_LENGTH = 120;

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	@Column(nullable = false, length = NAME_MAX_LENGTH)
	private String name;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private WorkspaceStatus status;

	@CreatedDate
	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	@LastModifiedDate
	@Column(nullable = false)
	private Instant updatedAt;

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
		this.status = WorkspaceStatus.ARCHIVED;
	}

	public boolean isArchived() {
		return status == WorkspaceStatus.ARCHIVED;
	}

	public void ensureActive() {
		if (isArchived()) {
			throw new WorkspaceArchivedException(id);
		}
	}

	private static String normalizeName(String name) {
		if (name == null) {
			throw new IllegalArgumentException("Workspace name must not be null");
		}
		String stripped = name.strip();
		if (stripped.isEmpty() || stripped.length() > NAME_MAX_LENGTH) {
			throw new IllegalArgumentException("Workspace name must be 1-" + NAME_MAX_LENGTH + " characters after trimming");
		}
		return stripped;
	}

	public UUID getId() {
		return id;
	}

	public String getName() {
		return name;
	}

	public WorkspaceStatus getStatus() {
		return status;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}

}

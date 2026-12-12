package com.onatarslan.deeptodo.todo;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import com.onatarslan.deeptodo.project.Project;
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
import jakarta.persistence.Version;
import org.hibernate.annotations.UuidGenerator;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

@Entity
@Table(name = "todos")
@EntityListeners(AuditingEntityListener.class)
public class Todo {

	static final int TITLE_MAX_LENGTH = 200;

	static final int DESCRIPTION_MAX_LENGTH = 2000;

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	@Column(nullable = false, updatable = false)
	private UUID workspaceId;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "project_id", nullable = false)
	private Project project;

	@Column(nullable = false, length = TITLE_MAX_LENGTH)
	private String title;

	@Column(length = DESCRIPTION_MAX_LENGTH)
	private String description;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private TodoStatus status;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private TodoPriority priority;

	private Instant dueAt;

	private Instant completedAt;

	@Version
	private long version;

	@CreatedDate
	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	@LastModifiedDate
	@Column(nullable = false)
	private Instant updatedAt;

	protected Todo() {
	}

	public Todo(Project project, String title, String description, TodoPriority priority, Instant dueAt) {
		Objects.requireNonNull(project, "Todo project must not be null");
		project.ensureActive();
		this.project = project;
		this.workspaceId = project.getWorkspaceId();
		this.title = normalizeTitle(title);
		this.description = normalizeDescription(description);
		this.priority = priority == null ? TodoPriority.MEDIUM : priority;
		this.status = TodoStatus.TODO;
		this.dueAt = dueAt;
	}

	public void changeStatus(TodoStatus newStatus, Instant now) {
		Objects.requireNonNull(newStatus, "Todo status must not be null");
		if (newStatus == status) {
			return;
		}
		if (!status.canTransitionTo(newStatus)) {
			throw new InvalidStatusTransitionException(id, status, newStatus);
		}
		this.status = newStatus;
		this.completedAt = newStatus == TodoStatus.DONE ? Objects.requireNonNull(now, "Completion time must not be null") : null;
	}

	private static String normalizeTitle(String title) {
		if (title == null) {
			throw new IllegalArgumentException("Todo title must not be null");
		}
		String stripped = title.strip();
		if (stripped.isEmpty() || stripped.length() > TITLE_MAX_LENGTH) {
			throw new IllegalArgumentException("Todo title must be 1-" + TITLE_MAX_LENGTH + " characters after trimming");
		}
		return stripped;
	}

	private static String normalizeDescription(String description) {
		if (description == null || description.isBlank()) {
			return null;
		}
		String stripped = description.strip();
		if (stripped.length() > DESCRIPTION_MAX_LENGTH) {
			throw new IllegalArgumentException("Todo description must be at most " + DESCRIPTION_MAX_LENGTH + " characters");
		}
		return stripped;
	}

	public UUID getId() {
		return id;
	}

	public UUID getWorkspaceId() {
		return workspaceId;
	}

	public UUID getProjectId() {
		return project.getId();
	}

	public String getTitle() {
		return title;
	}

	public String getDescription() {
		return description;
	}

	public TodoStatus getStatus() {
		return status;
	}

	public TodoPriority getPriority() {
		return priority;
	}

	public Instant getDueAt() {
		return dueAt;
	}

	public Instant getCompletedAt() {
		return completedAt;
	}

	public long getVersion() {
		return version;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}

}

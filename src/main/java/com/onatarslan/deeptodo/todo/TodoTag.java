package com.onatarslan.deeptodo.todo;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import com.onatarslan.deeptodo.tag.Tag;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.UuidGenerator;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

@Entity
@Table(name = "todo_tags")
@EntityListeners(AuditingEntityListener.class)
public class TodoTag {

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	@Column(nullable = false, updatable = false)
	private UUID workspaceId;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "todo_id", nullable = false, updatable = false)
	private Todo todo;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "tag_id", nullable = false, updatable = false)
	private Tag tag;

	@CreatedDate
	@Column(nullable = false, updatable = false)
	private Instant addedAt;

	protected TodoTag() {
	}

	public TodoTag(Todo todo, Tag tag) {
		Objects.requireNonNull(todo, "Tagged todo must not be null");
		Objects.requireNonNull(tag, "Tag must not be null");
		if (!todo.getWorkspaceId().equals(tag.getWorkspaceId())) {
			throw new IllegalArgumentException("Todo and tag must belong to the same workspace");
		}
		this.todo = todo;
		this.tag = tag;
		this.workspaceId = todo.getWorkspaceId();
	}

	public UUID getId() {
		return id;
	}

	public UUID getWorkspaceId() {
		return workspaceId;
	}

	public UUID getTodoId() {
		return todo.getId();
	}

	public UUID getTagId() {
		return tag.getId();
	}

	public Instant getAddedAt() {
		return addedAt;
	}

}

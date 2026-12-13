package com.onatarslan.deeptodo.tag;

import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.UuidGenerator;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

@Entity
@Table(name = "tags")
@EntityListeners(AuditingEntityListener.class)
public class Tag {

	static final int NAME_MAX_LENGTH = 50;

	private static final Pattern COLOR_PATTERN = Pattern.compile("#[0-9A-F]{6}");

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	@Column(nullable = false, updatable = false)
	private UUID workspaceId;

	@Column(nullable = false, length = NAME_MAX_LENGTH)
	private String name;

	@Column(length = 7)
	private String color;

	@CreatedDate
	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	@LastModifiedDate
	@Column(nullable = false)
	private Instant updatedAt;

	protected Tag() {
	}

	public Tag(UUID workspaceId, String name, String color) {
		this.workspaceId = Objects.requireNonNull(workspaceId, "Tag workspace must not be null");
		this.name = normalizeName(name);
		this.color = normalizeColor(color);
	}

	public void rename(String newName) {
		this.name = normalizeName(newName);
	}

	public void changeColor(String newColor) {
		this.color = normalizeColor(newColor);
	}

	static String normalizeName(String name) {
		if (name == null) {
			throw new IllegalArgumentException("Tag name must not be null");
		}
		String stripped = name.strip();
		if (stripped.isEmpty() || stripped.length() > NAME_MAX_LENGTH) {
			throw new IllegalArgumentException("Tag name must be 1-" + NAME_MAX_LENGTH + " characters after trimming");
		}
		return stripped;
	}

	static String normalizeColor(String color) {
		if (color == null) {
			return null;
		}
		String upper = color.toUpperCase(Locale.ROOT);
		if (!COLOR_PATTERN.matcher(upper).matches()) {
			throw new IllegalArgumentException("Tag color must be '#' followed by 6 hexadecimal digits");
		}
		return upper;
	}

	public UUID getId() {
		return id;
	}

	public UUID getWorkspaceId() {
		return workspaceId;
	}

	public String getName() {
		return name;
	}

	public String getColor() {
		return color;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}

}

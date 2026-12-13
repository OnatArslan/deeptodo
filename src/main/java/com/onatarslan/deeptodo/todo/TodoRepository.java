package com.onatarslan.deeptodo.todo;

import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface TodoRepository extends JpaRepository<Todo, UUID> {

	Optional<Todo> findByIdAndWorkspaceId(UUID id, UUID workspaceId);

	boolean existsByIdAndWorkspaceId(UUID id, UUID workspaceId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<Todo> findForUpdateByIdAndWorkspaceId(UUID id, UUID workspaceId);

}

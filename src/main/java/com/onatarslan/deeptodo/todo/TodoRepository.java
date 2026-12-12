package com.onatarslan.deeptodo.todo;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface TodoRepository extends JpaRepository<Todo, UUID> {

	Optional<Todo> findByIdAndWorkspaceId(UUID id, UUID workspaceId);

}

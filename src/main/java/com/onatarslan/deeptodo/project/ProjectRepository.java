package com.onatarslan.deeptodo.project;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ProjectRepository extends JpaRepository<Project, UUID> {

	Optional<Project> findByIdAndWorkspace_Id(UUID id, UUID workspaceId);

	List<Project> findAllByWorkspace_IdAndStatusOrderByNameAscIdAsc(UUID workspaceId, ProjectStatus status);

	@Query("""
			select exists (
				select 1 from Project p
				where p.workspace.id = :workspaceId and lower(p.name) = lower(:name)
			)
			""")
	boolean existsNameInWorkspace(UUID workspaceId, String name);

	@Query("""
			select exists (
				select 1 from Project p
				where p.workspace.id = :workspaceId and lower(p.name) = lower(:name) and p.id <> :excludedId
			)
			""")
	boolean existsNameInWorkspaceExcept(UUID workspaceId, String name, UUID excludedId);

}

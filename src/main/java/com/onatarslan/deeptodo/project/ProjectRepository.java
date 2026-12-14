package com.onatarslan.deeptodo.project;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProjectRepository extends JpaRepository<Project, UUID> {

	Optional<Project> findByIdAndWorkspace_Id(UUID id, UUID workspaceId);

	List<Project> findAllByWorkspace_IdAndStatusOrderByNameAscIdAsc(UUID workspaceId, ProjectStatus status);

	@Query("""
			select exists (
			    select 1 from Project p
			    where p.workspace.id = :workspaceId
			      and lower(p.name) = lower(:name)
			      and (:excludedId is null or p.id <> :excludedId)
			)
			""")
	boolean existsNameInWorkspace(@Param("workspaceId") UUID workspaceId, @Param("name") String name,
			@Param("excludedId") UUID excludedId);

}

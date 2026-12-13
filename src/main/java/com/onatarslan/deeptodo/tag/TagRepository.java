package com.onatarslan.deeptodo.tag;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface TagRepository extends JpaRepository<Tag, UUID> {

	Optional<Tag> findByIdAndWorkspaceId(UUID id, UUID workspaceId);

	@Query("select t from Tag t where t.workspaceId = :workspaceId order by lower(t.name), t.id")
	List<Tag> findAllInWorkspaceOrderByName(UUID workspaceId);

	@Query("""
			select exists (
				select 1 from Tag t
				where t.workspaceId = :workspaceId and lower(t.name) = lower(:name)
			)
			""")
	boolean existsNameInWorkspace(UUID workspaceId, String name);

	@Query("""
			select exists (
				select 1 from Tag t
				where t.workspaceId = :workspaceId and lower(t.name) = lower(:name) and t.id <> :excludedId
			)
			""")
	boolean existsNameInWorkspaceExcept(UUID workspaceId, String name, UUID excludedId);

}

package com.onatarslan.deeptodo.todo;

import java.util.List;
import java.util.UUID;

import com.onatarslan.deeptodo.tag.Tag;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface TodoTagRepository extends JpaRepository<TodoTag, UUID> {

	boolean existsByTodo_IdAndTag_Id(UUID todoId, UUID tagId);

	@Query("select tt.tag from TodoTag tt where tt.todo.id = :todoId order by lower(tt.tag.name), tt.tag.id")
	List<Tag> findTagsOfTodo(UUID todoId);

	@Modifying
	@Query("delete from TodoTag tt where tt.todo.id = :todoId and tt.tag.id = :tagId")
	int deleteLink(UUID todoId, UUID tagId);

	@Modifying
	@Query("delete from TodoTag tt where tt.todo.id = :todoId")
	int deleteLinksOfTodo(UUID todoId);

	@Modifying
	@Query("delete from TodoTag tt where tt.tag.id = :tagId")
	int deleteLinksOfTag(UUID tagId);

}

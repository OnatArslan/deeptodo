package com.onatarslan.deeptodo.project;

import static com.onatarslan.deeptodo.TestClockConfiguration.T0;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.UUID;

import com.onatarslan.deeptodo.DatabaseCleaner;
import com.onatarslan.deeptodo.IntegrationTest;
import com.onatarslan.deeptodo.MutableClock;
import com.onatarslan.deeptodo.common.ResourceNotFoundException;
import com.onatarslan.deeptodo.workspace.WorkspaceArchivedException;
import com.onatarslan.deeptodo.workspace.WorkspaceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

@IntegrationTest
class ProjectServiceTests {

	@Autowired
	ProjectService service;

	@Autowired
	WorkspaceService workspaceService;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	MutableClock clock;

	@Autowired
	DatabaseCleaner databaseCleaner;

	UUID workspaceId;

	@BeforeEach
	void setUp() {
		databaseCleaner.clean();
		clock.setInstant(T0);
		workspaceId = workspaceService.create("Thesis Team").getId();
	}

	@Test
	void createTrimsNameStartsActiveAndBelongsToWorkspace() {
		UUID id = service.create(workspaceId, "  Literature  ", null).getId();

		Project stored = service.get(workspaceId, id);
		assertThat(stored.getName()).isEqualTo("Literature");
		assertThat(stored.getDescription()).isNull();
		assertThat(stored.getStatus()).isEqualTo(ProjectStatus.ACTIVE);
		assertThat(stored.getId().version()).isEqualTo(7);
		assertThat(stored.getWorkspaceId()).isEqualTo(workspaceId);
		assertThat(stored.getCreatedAt()).isEqualTo(T0);
		assertThat(stored.getUpdatedAt()).isEqualTo(T0);
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "   "})
	void createRejectsBlankName(String name) {
		assertThatThrownBy(() -> service.create(workspaceId, name, null)).isInstanceOf(IllegalArgumentException.class);
		assertThat(service.list(workspaceId, ProjectStatus.ACTIVE)).isEmpty();
	}

	@Test
	void descriptionIsTrimmedBlankBecomesNullAndLengthIsLimited() {
		assertThat(service.create(workspaceId, "Writing", " Draft chapters ").getDescription()).isEqualTo("Draft chapters");
		assertThat(service.create(workspaceId, "Experiments", "   ").getDescription()).isNull();
		assertThatThrownBy(() -> service.create(workspaceId, "Reading", "a".repeat(1001)))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void nameIsUniquePerWorkspaceIgnoringCase() {
		service.create(workspaceId, "Literatür", null);

		assertThatThrownBy(() -> service.create(workspaceId, "LİTERATÜR", null))
			.isInstanceOf(DuplicateProjectNameException.class);

		UUID otherWorkspaceId = workspaceService.create("Startup").getId();
		assertThat(service.create(otherWorkspaceId, "Literatür", null).getName()).isEqualTo("Literatür");
	}

	@Test
	void uniquenessCheckFoldsCaseLikeTheIndex() {
		service.create(workspaceId, "ılık", null);

		assertThat(service.create(workspaceId, "ilik", null).getName()).isEqualTo("ilik");
	}

	@Test
	void archivedProjectKeepsItsName() {
		UUID id = service.create(workspaceId, "Literature", null).getId();
		service.archive(workspaceId, id);

		assertThatThrownBy(() -> service.create(workspaceId, "literature", null))
			.isInstanceOf(DuplicateProjectNameException.class);
	}

	@Test
	void renameToOwnNameWithDifferentCaseIsAllowed() {
		UUID id = service.create(workspaceId, "Thesis", null).getId();
		clock.advance(Duration.ofHours(1));

		service.rename(workspaceId, id, "THESIS");

		Project stored = service.get(workspaceId, id);
		assertThat(stored.getName()).isEqualTo("THESIS");
		assertThat(stored.getUpdatedAt()).isEqualTo(T0.plus(Duration.ofHours(1)));
	}

	@Test
	void renameToNameOfAnotherProjectFails() {
		service.create(workspaceId, "Thesis", null);
		UUID id = service.create(workspaceId, "Draft", null).getId();

		assertThatThrownBy(() -> service.rename(workspaceId, id, " thesis "))
			.isInstanceOf(DuplicateProjectNameException.class);
		assertThat(service.get(workspaceId, id).getName()).isEqualTo("Draft");
	}

	@Test
	void changeDescriptionWithBlankClearsIt() {
		UUID id = service.create(workspaceId, "Writing", "Draft chapters").getId();

		service.changeDescription(workspaceId, id, "  ");

		assertThat(service.get(workspaceId, id).getDescription()).isNull();
	}

	@Test
	void databaseEnforcesUniquenessForeignKeyAndChecks() {
		service.create(workspaceId, "Literature", null);
		String insert = "INSERT INTO projects (id, workspace_id, name, description, status, created_at, updated_at) "
				+ "VALUES (?, ?, ?, ?, 'ACTIVE', now(), now())";

		assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), workspaceId, "LITERATURE", null))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("uq_projects_workspace_name");
		assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), UUID.randomUUID(), "Orphan", null))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("fk_projects_workspace");
		assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), workspaceId, " \t ", null))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_projects_name_not_blank");
		assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), workspaceId, "Writing", "  "))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_projects_description_not_blank");
	}

	@Test
	void projectOfAnotherWorkspaceIsNotFound() {
		UUID id = service.create(workspaceId, "Literature", null).getId();
		UUID otherWorkspaceId = workspaceService.create("Startup").getId();

		assertThatThrownBy(() -> service.get(otherWorkspaceId, id)).isInstanceOf(ResourceNotFoundException.class);
		assertThatThrownBy(() -> service.rename(otherWorkspaceId, id, "Stolen"))
			.isInstanceOf(ResourceNotFoundException.class);
		assertThatThrownBy(() -> service.archive(otherWorkspaceId, id)).isInstanceOf(ResourceNotFoundException.class);
		assertThat(service.get(workspaceId, id).getStatus()).isEqualTo(ProjectStatus.ACTIVE);
	}

	@Test
	void unknownWorkspaceIsNotFound() {
		UUID unknown = UUID.randomUUID();

		assertThatThrownBy(() -> service.create(unknown, "Literature", null))
			.isInstanceOf(ResourceNotFoundException.class);
		assertThatThrownBy(() -> service.list(unknown, ProjectStatus.ACTIVE))
			.isInstanceOf(ResourceNotFoundException.class);
	}

	@Test
	void archivedWorkspaceIsReadOnlyForProjects() {
		UUID id = service.create(workspaceId, "Literature", null).getId();
		workspaceService.archive(workspaceId);

		assertThatThrownBy(() -> service.create(workspaceId, "Writing", null))
			.isInstanceOf(WorkspaceArchivedException.class);
		assertThatThrownBy(() -> service.rename(workspaceId, id, "Reading"))
			.isInstanceOf(WorkspaceArchivedException.class);
		assertThatThrownBy(() -> service.archive(workspaceId, id)).isInstanceOf(WorkspaceArchivedException.class);
		assertThat(service.list(workspaceId, ProjectStatus.ACTIVE)).extracting(Project::getName)
			.containsExactly("Literature");
	}

	@Test
	void archivedProjectIsReadOnlyAndArchivingTwiceChangesNothing() {
		UUID id = service.create(workspaceId, "Literature", null).getId();
		clock.advance(Duration.ofHours(1));
		service.archive(workspaceId, id);
		clock.advance(Duration.ofHours(1));

		service.archive(workspaceId, id);

		assertThatThrownBy(() -> service.rename(workspaceId, id, "Reading"))
			.isInstanceOf(ProjectArchivedException.class);
		assertThatThrownBy(() -> service.changeDescription(workspaceId, id, "Papers"))
			.isInstanceOf(ProjectArchivedException.class);
		Project stored = service.get(workspaceId, id);
		assertThat(stored.getStatus()).isEqualTo(ProjectStatus.ARCHIVED);
		assertThat(stored.getUpdatedAt()).isEqualTo(T0.plus(Duration.ofHours(1)));
	}

	@Test
	void listReturnsOnlyThisWorkspaceFilteredByStatusSortedByName() {
		service.create(workspaceId, "Writing", null);
		service.create(workspaceId, "Experiments", null);
		UUID archived = service.create(workspaceId, "Literature", null).getId();
		service.archive(workspaceId, archived);
		UUID otherWorkspaceId = workspaceService.create("Startup").getId();
		service.create(otherWorkspaceId, "Marketing", null);

		assertThat(service.list(workspaceId, ProjectStatus.ACTIVE)).extracting(Project::getName)
			.containsExactly("Experiments", "Writing");
		assertThat(service.list(workspaceId, ProjectStatus.ARCHIVED)).extracting(Project::getName)
			.containsExactly("Literature");
	}

}

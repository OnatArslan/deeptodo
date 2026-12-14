package com.onatarslan.deeptodo.project;

import static com.onatarslan.deeptodo.TestClockConfiguration.T0;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import com.onatarslan.deeptodo.IntegrationTest;
import com.onatarslan.deeptodo.MutableClock;
import com.onatarslan.deeptodo.common.NotFoundException;
import com.onatarslan.deeptodo.workspace.WorkspaceArchivedException;
import com.onatarslan.deeptodo.workspace.WorkspaceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

@IntegrationTest
class ProjectServiceTests {

	private static final Duration ONE_HOUR = Duration.ofHours(1);

	@Autowired
	ProjectService service;

	@Autowired
	WorkspaceService workspaceService;

	@Autowired
	MutableClock clock;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	DataSource dataSource;

	UUID workspaceId;

	UUID otherWorkspaceId;

	@BeforeEach
	void resetState() {
		jdbc.execute("TRUNCATE workspaces CASCADE");
		clock.setInstant(T0);
		workspaceId = workspaceService.create("Thesis Team").getId();
		otherWorkspaceId = workspaceService.create("Home").getId();
	}

	@Test
	void createTrimsFieldsStartsActiveAndBindsWorkspace() {
		Project created = service.create(workspaceId, "  Literature  ", "   ");

		Project loaded = service.get(workspaceId, created.getId());
		assertThat(loaded.getId().version()).isEqualTo(7);
		assertThat(loaded.getWorkspace().getId()).isEqualTo(workspaceId);
		assertThat(loaded.getName()).isEqualTo("Literature");
		assertThat(loaded.getDescription()).isNull();
		assertThat(loaded.getStatus()).isEqualTo(ProjectStatus.ACTIVE);
		assertThat(loaded.getCreatedAt()).isEqualTo(T0);
		assertThat(loaded.getUpdatedAt()).isEqualTo(T0);
	}

	@Test
	void nameIsUniqueCaseInsensitivelyWithinWorkspace() {
		service.create(workspaceId, "Literature", null);

		assertThatThrownBy(() -> service.create(workspaceId, "LITERATURE", null))
			.isInstanceOf(ProjectNameTakenException.class);
		assertThat(service.create(otherWorkspaceId, "Literature", null).getName()).isEqualTo("Literature");
	}

	@Test
	void dottedCapitalIConflictsWithLowercaseName() {
		service.create(workspaceId, "istanbul office", null);

		assertThatThrownBy(() -> service.create(workspaceId, "İSTANBUL OFFICE", null))
			.isInstanceOf(ProjectNameTakenException.class);
	}

	@Test
	void archivedProjectKeepsItsName() {
		service.archive(workspaceId, service.create(workspaceId, "Experiments", null).getId());

		assertThatThrownBy(() -> service.create(workspaceId, "experiments", null))
			.isInstanceOf(ProjectNameTakenException.class);
	}

	@Test
	void renameToOwnNameInDifferentCaseIsAllowed() {
		UUID id = service.create(workspaceId, "Writing", null).getId();
		clock.advance(ONE_HOUR);

		service.rename(workspaceId, id, "WRITING");

		Project loaded = service.get(workspaceId, id);
		assertThat(loaded.getName()).isEqualTo("WRITING");
		assertThat(loaded.getUpdatedAt()).isEqualTo(T0.plus(ONE_HOUR));
	}

	@Test
	void renameToAnotherProjectsNameIsConflict() {
		service.create(workspaceId, "Literature", null);
		UUID id = service.create(workspaceId, "Writing", null).getId();

		assertThatThrownBy(() -> service.rename(workspaceId, id, " literature "))
			.isInstanceOf(ProjectNameTakenException.class);
		assertThat(service.get(workspaceId, id).getName()).isEqualTo("Writing");
	}

	@Test
	void projectOfAnotherWorkspaceIsNotFound() {
		UUID id = service.create(workspaceId, "Literature", null).getId();

		assertThatThrownBy(() -> service.get(otherWorkspaceId, id)).isInstanceOf(NotFoundException.class);
		assertThatThrownBy(() -> service.rename(otherWorkspaceId, id, "Stolen"))
			.isInstanceOf(NotFoundException.class);
		assertThatThrownBy(() -> service.archive(otherWorkspaceId, id)).isInstanceOf(NotFoundException.class);
		assertThat(service.get(workspaceId, id).getStatus()).isEqualTo(ProjectStatus.ACTIVE);
	}

	@Test
	void unknownWorkspaceIsNotFound() {
		UUID unknown = UUID.randomUUID();

		assertThatThrownBy(() -> service.create(unknown, "Literature", null)).isInstanceOf(NotFoundException.class);
		assertThatThrownBy(() -> service.list(unknown, ProjectStatus.ACTIVE)).isInstanceOf(NotFoundException.class);
	}

	@Test
	void archivedWorkspaceIsReadOnly() {
		UUID id = service.create(workspaceId, "Literature", null).getId();
		workspaceService.archive(workspaceId);

		assertThatThrownBy(() -> service.create(workspaceId, "Writing", null))
			.isInstanceOf(WorkspaceArchivedException.class);
		assertThatThrownBy(() -> service.rename(workspaceId, id, "Writing"))
			.isInstanceOf(WorkspaceArchivedException.class);
		assertThatThrownBy(() -> service.changeDescription(workspaceId, id, "Notes"))
			.isInstanceOf(WorkspaceArchivedException.class);
		assertThatThrownBy(() -> service.archive(workspaceId, id)).isInstanceOf(WorkspaceArchivedException.class);
		assertThat(service.get(workspaceId, id).getName()).isEqualTo("Literature");
	}

	@Test
	void archivedProjectIsReadOnlyAndArchiveIsIdempotent() {
		UUID id = service.create(workspaceId, "Literature", "Sources").getId();
		clock.advance(ONE_HOUR);
		service.archive(workspaceId, id);
		clock.advance(ONE_HOUR);

		service.archive(workspaceId, id);

		assertThatThrownBy(() -> service.rename(workspaceId, id, "Writing"))
			.isInstanceOf(ProjectArchivedException.class);
		assertThatThrownBy(() -> service.changeDescription(workspaceId, id, "Notes"))
			.isInstanceOf(ProjectArchivedException.class);
		Project loaded = service.get(workspaceId, id);
		assertThat(loaded.getStatus()).isEqualTo(ProjectStatus.ARCHIVED);
		assertThat(loaded.getDescription()).isEqualTo("Sources");
		assertThat(loaded.getUpdatedAt()).isEqualTo(T0.plus(ONE_HOUR));
	}

	@Test
	void descriptionIsTrimmedClearedAndLimitedInCodePoints() {
		UUID id = service.create(workspaceId, "Literature", "  Sources  ").getId();
		assertThat(service.get(workspaceId, id).getDescription()).isEqualTo("Sources");

		service.changeDescription(workspaceId, id, "   ");
		assertThat(service.get(workspaceId, id).getDescription()).isNull();

		String max = "😀".repeat(Project.DESCRIPTION_MAX_LENGTH);
		service.changeDescription(workspaceId, id, max);
		assertThat(service.get(workspaceId, id).getDescription()).isEqualTo(max);
		assertThatThrownBy(() -> service.changeDescription(workspaceId, id, max + "😀"))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void listIsScopedToWorkspaceFilteredByStatusAndSortedByName() {
		service.create(workspaceId, "Writing", null);
		service.create(workspaceId, "Experiments", null);
		service.archive(workspaceId, service.create(workspaceId, "Literature", null).getId());
		service.create(otherWorkspaceId, "Groceries", null);

		assertThat(service.list(workspaceId, ProjectStatus.ACTIVE)).extracting(Project::getName)
			.containsExactly("Experiments", "Writing");
		assertThat(service.list(workspaceId, ProjectStatus.ARCHIVED)).extracting(Project::getName)
			.containsExactly("Literature");
	}

	@Test
	void concurrentDuplicateCaughtByIndexIsTranslatedToConflict() throws Exception {
		try (Connection other = dataSource.getConnection()) {
			other.setAutoCommit(false);
			try (PreparedStatement insert = other.prepareStatement(
					"INSERT INTO projects (id, workspace_id, name, status, created_at, updated_at) "
							+ "VALUES (?, ?, 'Literature', 'ACTIVE', now(), now())")) {
				insert.setObject(1, UUID.randomUUID());
				insert.setObject(2, workspaceId);
				insert.executeUpdate();
			}

			CompletableFuture<Project> attempt = CompletableFuture
				.supplyAsync(() -> service.create(workspaceId, "literature", null));
			try {
				await().atMost(Duration.ofSeconds(10)).until(this::someoneWaitsOnLock);
			}
			finally {
				other.commit();
			}

			assertThatThrownBy(() -> attempt.get(10, TimeUnit.SECONDS)).isInstanceOf(ExecutionException.class)
				.cause()
				.isInstanceOf(ProjectNameTakenException.class)
				.cause()
				.isInstanceOf(DataIntegrityViolationException.class);
		}
		assertThat(jdbc.queryForObject("SELECT count(*) FROM projects", Integer.class)).isEqualTo(1);
	}

	@Test
	void databaseRejectsInvalidRows() {
		insertRaw(workspaceId, "Literature", null, "ACTIVE");

		assertRejected(() -> insertRaw(workspaceId, "LITERATURE", null, "ACTIVE"), "uq_projects_workspace_name");
		assertRejected(() -> insertRaw(UUID.randomUUID(), "Writing", null, "ACTIVE"), "fk_projects_workspace");
		assertRejected(() -> insertRaw(workspaceId, " Writing ", null, "ACTIVE"), "ck_projects_name");
		assertRejected(() -> insertRaw(workspaceId, "Writing", "", "ACTIVE"), "ck_projects_description");
		assertRejected(() -> insertRaw(workspaceId, "Writing", null, "DELETED"), "ck_projects_status");
	}

	private boolean someoneWaitsOnLock() {
		Integer waiting = jdbc.queryForObject(
				"SELECT count(*) FROM pg_stat_activity WHERE datname = current_database() AND wait_event_type = 'Lock'",
				Integer.class);
		return waiting != null && waiting > 0;
	}

	private void insertRaw(UUID wsId, String name, String description, String status) {
		jdbc.update("INSERT INTO projects (id, workspace_id, name, description, status, created_at, updated_at) "
				+ "VALUES (?, ?, ?, ?, ?, now(), now())", UUID.randomUUID(), wsId, name, description, status);
	}

	private static void assertRejected(Runnable insert, String constraint) {
		assertThatThrownBy(insert::run).isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining(constraint);
	}

}

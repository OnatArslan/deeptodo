package com.onatarslan.deeptodo.workspace;

import static com.onatarslan.deeptodo.TestClockConfiguration.T0;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.UUID;

import com.onatarslan.deeptodo.DatabaseCleaner;
import com.onatarslan.deeptodo.IntegrationTest;
import com.onatarslan.deeptodo.MutableClock;
import com.onatarslan.deeptodo.common.ResourceNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

@IntegrationTest
class WorkspaceServiceTests {

	@Autowired
	WorkspaceService service;

	@Autowired
	WorkspaceRepository repository;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	MutableClock clock;

	@Autowired
	DatabaseCleaner databaseCleaner;

	@BeforeEach
	void resetState() {
		databaseCleaner.clean();
		clock.setInstant(T0);
	}

	@Test
	void createTrimsNameStartsActiveAndStampsAuditFields() {
		Workspace created = service.create("  Thesis Team  ");

		Workspace stored = repository.findById(created.getId()).orElseThrow();
		assertThat(stored.getName()).isEqualTo("Thesis Team");
		assertThat(stored.getStatus()).isEqualTo(WorkspaceStatus.ACTIVE);
		assertThat(stored.getId().version()).isEqualTo(7);
		assertThat(stored.getCreatedAt()).isEqualTo(T0);
		assertThat(stored.getUpdatedAt()).isEqualTo(T0);
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "   ", "\t\n"})
	void createRejectsBlankName(String name) {
		assertThatThrownBy(() -> service.create(name)).isInstanceOf(IllegalArgumentException.class);
		assertThat(repository.count()).isZero();
	}

	@Test
	void createRejectsNameLongerThan120Characters() {
		assertThat(service.create("a".repeat(120)).getName()).hasSize(120);
		assertThatThrownBy(() -> service.create("a".repeat(121))).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void databaseRejectsBlankNameAndUnknownStatus() {
		String insert = "INSERT INTO workspaces (id, name, status, created_at, updated_at) VALUES (?, ?, ?, now(), now())";

		assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), " \t ", "ACTIVE"))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_workspaces_name_not_blank");
		assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), "Home", "DELETED"))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_workspaces_status");
	}

	@Test
	void renameIsFlushedOnCommitWithoutSave() {
		UUID id = service.create("Home").getId();
		clock.advance(Duration.ofHours(1));

		service.rename(id, "  Family  ");

		Workspace stored = repository.findById(id).orElseThrow();
		assertThat(stored.getName()).isEqualTo("Family");
		assertThat(stored.getCreatedAt()).isEqualTo(T0);
		assertThat(stored.getUpdatedAt()).isEqualTo(T0.plus(Duration.ofHours(1)));
	}

	@Test
	void renameOfArchivedWorkspaceFails() {
		UUID id = service.create("Home").getId();
		service.archive(id);

		assertThatThrownBy(() -> service.rename(id, "Family")).isInstanceOf(WorkspaceArchivedException.class);
		assertThat(repository.findById(id).orElseThrow().getName()).isEqualTo("Home");
	}

	@Test
	void archiveTwiceChangesNothingTheSecondTime() {
		UUID id = service.create("Home").getId();
		clock.advance(Duration.ofHours(1));
		service.archive(id);
		clock.advance(Duration.ofHours(1));

		service.archive(id);

		Workspace stored = repository.findById(id).orElseThrow();
		assertThat(stored.getStatus()).isEqualTo(WorkspaceStatus.ARCHIVED);
		assertThat(stored.getUpdatedAt()).isEqualTo(T0.plus(Duration.ofHours(1)));
	}

	@Test
	void getOfUnknownIdFails() {
		assertThatThrownBy(() -> service.get(UUID.randomUUID())).isInstanceOf(ResourceNotFoundException.class);
	}

	@Test
	void requireExistsFailsOnlyForUnknownId() {
		UUID id = service.create("Home").getId();

		service.requireExists(id);
		assertThatThrownBy(() -> service.requireExists(UUID.randomUUID())).isInstanceOf(ResourceNotFoundException.class);
	}

	@Test
	void listReturnsRequestedStatusSortedByName() {
		service.create("Startup");
		service.create("Home");
		UUID archived = service.create("Archive Me").getId();
		service.archive(archived);

		assertThat(service.list(WorkspaceStatus.ACTIVE)).extracting(Workspace::getName).containsExactly("Home", "Startup");
		assertThat(service.list(WorkspaceStatus.ARCHIVED)).extracting(Workspace::getName).containsExactly("Archive Me");
	}

}

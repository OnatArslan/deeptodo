package com.onatarslan.deeptodo.workspace;

import static com.onatarslan.deeptodo.TestClockConfiguration.T0;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.UUID;

import com.onatarslan.deeptodo.IntegrationTest;
import com.onatarslan.deeptodo.MutableClock;
import com.onatarslan.deeptodo.common.NotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

@IntegrationTest
class WorkspaceServiceTests {

	private static final Duration ONE_HOUR = Duration.ofHours(1);

	@Autowired
	WorkspaceService service;

	@Autowired
	MutableClock clock;

	@Autowired
	JdbcTemplate jdbc;

	@BeforeEach
	void resetState() {
		jdbc.execute("TRUNCATE workspaces CASCADE");
		clock.setInstant(T0);
	}

	@Test
	void createTrimsNameStartsActiveAndStampsTimes() {
		Workspace created = service.create("  Thesis Team  ");

		Workspace loaded = service.get(created.getId());
		assertThat(loaded.getId().version()).isEqualTo(7);
		assertThat(loaded.getName()).isEqualTo("Thesis Team");
		assertThat(loaded.getStatus()).isEqualTo(WorkspaceStatus.ACTIVE);
		assertThat(loaded.getCreatedAt()).isEqualTo(T0);
		assertThat(loaded.getUpdatedAt()).isEqualTo(T0);
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = { "   ", "\t\n" })
	void createRejectsBlankName(String name) {
		assertThatThrownBy(() -> service.create(name)).isInstanceOf(IllegalArgumentException.class);
		assertThat(rowCount()).isZero();
	}

	@Test
	void createCountsNameLengthInCodePoints() {
		String maxEmoji = "😀".repeat(Workspace.NAME_MAX_LENGTH);

		assertThat(service.create(maxEmoji).getName()).isEqualTo(maxEmoji);
		assertThatThrownBy(() -> service.create(maxEmoji + "😀")).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> service.create("x".repeat(Workspace.NAME_MAX_LENGTH + 1)))
			.isInstanceOf(IllegalArgumentException.class);
		assertThat(rowCount()).isEqualTo(1);
	}

	@Test
	void getUnknownIdThrowsNotFound() {
		assertThatThrownBy(() -> service.get(UUID.randomUUID())).isInstanceOf(NotFoundException.class);
	}

	@Test
	void renameUpdatesNameAndUpdatedAtOnly() {
		UUID id = service.create("Home").getId();
		clock.advance(ONE_HOUR);

		service.rename(id, " Family ");

		Workspace loaded = service.get(id);
		assertThat(loaded.getName()).isEqualTo("Family");
		assertThat(loaded.getCreatedAt()).isEqualTo(T0);
		assertThat(loaded.getUpdatedAt()).isEqualTo(T0.plus(ONE_HOUR));
	}

	@Test
	void renameOfArchivedWorkspaceIsConflict() {
		UUID id = service.create("Home").getId();
		service.archive(id);

		assertThatThrownBy(() -> service.rename(id, "Family")).isInstanceOf(WorkspaceArchivedException.class);
		assertThat(service.get(id).getName()).isEqualTo("Home");
	}

	@Test
	void archiveIsIdempotent() {
		UUID id = service.create("Home").getId();
		clock.advance(ONE_HOUR);
		service.archive(id);
		clock.advance(ONE_HOUR);

		service.archive(id);

		Workspace loaded = service.get(id);
		assertThat(loaded.getStatus()).isEqualTo(WorkspaceStatus.ARCHIVED);
		assertThat(loaded.getUpdatedAt()).isEqualTo(T0.plus(ONE_HOUR));
	}

	@Test
	void listFiltersByStatusAndSortsByName() {
		service.create("Gamma");
		service.create("Alpha");
		service.create("Beta");
		service.archive(service.create("Delta").getId());

		assertThat(service.list(WorkspaceStatus.ACTIVE)).extracting(Workspace::getName)
			.containsExactly("Alpha", "Beta", "Gamma");
		assertThat(service.list(WorkspaceStatus.ARCHIVED)).extracting(Workspace::getName)
			.containsExactly("Delta");
	}

	@ParameterizedTest
	@CsvSource({
			"'',      ACTIVE,  ck_workspaces_name",
			"' x ',   ACTIVE,  ck_workspaces_name",
			"Thesis,  DELETED, ck_workspaces_status" })
	void databaseRejectsInvalidRows(String name, String status, String constraint) {
		assertThatThrownBy(() -> jdbc.update(
				"INSERT INTO workspaces (id, name, status, created_at, updated_at) VALUES (?, ?, ?, now(), now())",
				UUID.randomUUID(), name, status))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining(constraint);
	}

	private int rowCount() {
		return jdbc.queryForObject("SELECT count(*) FROM workspaces", Integer.class);
	}

}

package com.onatarslan.deeptodo;

import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;

public class DatabaseCleaner {

	private final JdbcTemplate jdbc;

	private String truncateStatement;

	public DatabaseCleaner(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	public void clean() {
		if (truncateStatement == null) {
			List<String> tables = jdbc.queryForList(
					"SELECT tablename FROM pg_tables WHERE schemaname = 'public' AND tablename <> 'flyway_schema_history'",
					String.class);
			truncateStatement = "TRUNCATE " + String.join(", ", tables) + " CASCADE";
		}
		jdbc.execute(truncateStatement);
	}

}

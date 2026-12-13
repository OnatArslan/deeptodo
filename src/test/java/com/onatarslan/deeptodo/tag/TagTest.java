package com.onatarslan.deeptodo.tag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class TagTest {

	static final UUID WORKSPACE_ID = UUID.randomUUID();

	@Test
	void nameIsTrimmedAndColorIsUppercased() {
		Tag tag = new Tag(WORKSPACE_ID, "  urgent  ", "#e11d48");

		assertThat(tag.getWorkspaceId()).isEqualTo(WORKSPACE_ID);
		assertThat(tag.getName()).isEqualTo("urgent");
		assertThat(tag.getColor()).isEqualTo("#E11D48");
	}

	@Test
	void colorIsOptional() {
		assertThat(new Tag(WORKSPACE_ID, "urgent", null).getColor()).isNull();
	}

	@Test
	void nameOfMaxLengthIsAccepted() {
		String name = "a".repeat(Tag.NAME_MAX_LENGTH);

		assertThat(new Tag(WORKSPACE_ID, "  " + name + "  ", null).getName()).isEqualTo(name);
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = { "   ", "\t\n" })
	void blankNameIsRejected(String name) {
		assertThatThrownBy(() -> new Tag(WORKSPACE_ID, name, null)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void tooLongNameIsRejected() {
		String name = "a".repeat(Tag.NAME_MAX_LENGTH + 1);

		assertThatThrownBy(() -> new Tag(WORKSPACE_ID, name, null)).isInstanceOf(IllegalArgumentException.class);
	}

	@ParameterizedTest
	@ValueSource(strings = { "red", "#E11", "E11D48", "#E11D4", "#E11D488", "#GGGGGG", " #E11D48", "" })
	void malformedColorIsRejected(String color) {
		assertThatThrownBy(() -> new Tag(WORKSPACE_ID, "urgent", color)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void renameAndChangeColorApplyTheSameRules() {
		Tag tag = new Tag(WORKSPACE_ID, "urgent", "#E11D48");

		tag.rename("  blocked ");
		tag.changeColor("#00ff00");
		assertThat(tag.getName()).isEqualTo("blocked");
		assertThat(tag.getColor()).isEqualTo("#00FF00");

		tag.changeColor(null);
		assertThat(tag.getColor()).isNull();

		assertThatThrownBy(() -> tag.rename(" ")).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> tag.changeColor("green")).isInstanceOf(IllegalArgumentException.class);
		assertThat(tag.getName()).isEqualTo("blocked");
	}

}

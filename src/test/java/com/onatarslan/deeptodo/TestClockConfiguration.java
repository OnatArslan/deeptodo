package com.onatarslan.deeptodo;

import java.time.Instant;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@TestConfiguration(proxyBeanMethods = false)
public class TestClockConfiguration {

	public static final Instant T0 = Instant.parse("2026-01-01T09:00:00Z");

	@Bean
	@Primary
	MutableClock testClock() {
		return new MutableClock(T0);
	}

}

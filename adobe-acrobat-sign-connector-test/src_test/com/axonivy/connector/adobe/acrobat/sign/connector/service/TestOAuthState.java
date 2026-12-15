package com.axonivy.connector.adobe.acrobat.sign.connector.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import ch.ivyteam.util.IAttributeStore;

class TestOAuthState {
	private static final long PROJECT = 1;
	private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

	private final IAttributeStore<Object> session = new SessionAttributes();

	@Test
	void acceptsMatchingStateOnlyOnce() {
		String state = OAuthState.issue(session, PROJECT, NOW);

		assertThat(OAuthState.consume(session, PROJECT, state, NOW)).isTrue();
		assertThat(OAuthState.consume(session, PROJECT, state, NOW)).isFalse();
	}

	@Test
	void rejectsMissingOrMismatchedStateWithoutCancellingPendingAuthorization() {
		String state = OAuthState.issue(session, PROJECT, NOW);

		assertThat(OAuthState.consume(session, PROJECT, null, NOW)).isFalse();
		assertThat(OAuthState.consume(session, PROJECT, "", NOW)).isFalse();
		assertThat(OAuthState.consume(session, PROJECT, "different-state", NOW)).isFalse();
		assertThat(OAuthState.consume(session, PROJECT, state, NOW)).isTrue();
	}

	@Test
	void rejectsExpiredState() {
		String state = OAuthState.issue(session, PROJECT, NOW);

		assertThat(OAuthState.consume(session, PROJECT, state, NOW.plusSeconds(600))).isFalse();
	}

	@Test
	void rejectsStateInAnotherSessionOrProject() {
		String state = OAuthState.issue(session, PROJECT, NOW);

		assertThat(OAuthState.consume(new SessionAttributes(), PROJECT, state, NOW)).isFalse();
		assertThat(OAuthState.consume(session, PROJECT + 1, state, NOW)).isFalse();
		assertThat(OAuthState.consume(session, PROJECT, state, NOW)).isTrue();
	}

	@Test
	void startingAgainInvalidatesThePreviousState() {
		String previous = OAuthState.issue(session, PROJECT, NOW);
		String current = OAuthState.issue(session, PROJECT, NOW);

		assertThat(OAuthState.consume(session, PROJECT, previous, NOW)).isFalse();
		assertThat(OAuthState.consume(session, PROJECT, current, NOW)).isTrue();
	}

	private static final class SessionAttributes implements IAttributeStore<Object> {
		private final Map<String, Object> values = new HashMap<>();

		@Override
		public Object setAttribute(String name, Object value) {
			return values.put(name, value);
		}

		@Override
		public Object getAttribute(String name) {
			return values.get(name);
		}

		@Override
		public Object removeAttribute(String name) {
			return values.remove(name);
		}

		@Override
		public Set<String> getAttributeNames() {
			return values.keySet();
		}
	}
}

package com.axonivy.connector.adobe.acrobat.sign.connector.service;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import ch.ivyteam.util.IAttributeStore;

record OAuthState(String nonce, Instant expiresAt) {
	private static final Duration LIFETIME = Duration.ofMinutes(10);

	static String issue(IAttributeStore<Object> session, long projectId, Instant now) {
		var pending = new OAuthState(UUID.randomUUID().toString(), now.plus(LIFETIME));
		synchronized (session) {
			session.setAttribute(key(projectId), pending);
		}
		return pending.nonce();
	}

	static boolean consume(IAttributeStore<Object> session, long projectId, String nonce, Instant now) {
		String key = key(projectId);
		synchronized (session) {
			if (!(session.getAttribute(key) instanceof OAuthState pending)) {
				return false;
			}
			if (!now.isBefore(pending.expiresAt())) {
				session.removeAttribute(key);
				return false;
			}
			if (!pending.nonce().equals(nonce)) {
				return false;
			}
			session.removeAttribute(key);
			return true;
		}
	}

	private static String key(long projectId) {
		return OAuthState.class.getName() + "." + projectId;
	}
}

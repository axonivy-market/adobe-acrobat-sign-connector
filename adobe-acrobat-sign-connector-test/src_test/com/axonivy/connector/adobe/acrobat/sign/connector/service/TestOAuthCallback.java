package com.axonivy.connector.adobe.acrobat.sign.connector.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import com.axonivy.connector.adobe.acrobat.sign.connector.enums.AdobeVariable;
import com.sun.net.httpserver.HttpServer;

import ch.ivyteam.ivy.application.app.Application;
import ch.ivyteam.ivy.bpm.engine.client.BpmClient;
import ch.ivyteam.ivy.bpm.engine.client.element.BpmProcess;
import ch.ivyteam.ivy.bpm.exec.client.IvyProcessTest;
import ch.ivyteam.ivy.environment.AppFixture;
import ch.ivyteam.ivy.security.ISession;
import ch.ivyteam.ivy.security.exec.Sudo;

@IvyProcessTest(enableWebServer = true)
class TestOAuthCallback {
	private static final String CONNECTOR = "adobe-acrobat-sign-connector";
	private static final BpmProcess ADMIN_SETUP = BpmProcess.path("Setup/AdminSetup");
	private static final byte[] TOKEN_RESPONSE = """
			{"access_token":"test-access","refresh_token":"test-refresh"}
			""".getBytes(StandardCharsets.UTF_8);

	@Test
	void onlyMatchingCallbackReachesTheTokenEndpoint(BpmClient bpm, AppFixture fixture) throws IOException {
		var requests = new AtomicInteger();
		var provider = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		provider.createContext("/token", exchange -> {
			try (exchange) {
				requests.incrementAndGet();
				exchange.getResponseHeaders().set("Content-Type", "application/json");
				exchange.sendResponseHeaders(200, TOKEN_RESPONSE.length);
				exchange.getResponseBody().write(TOKEN_RESPONSE);
			}
		});
		provider.start();
		try {
			fixture.var(AdobeVariable.BASE_URI.getVariableName(), "http://127.0.0.1:" + provider.getAddress().getPort());
			fixture.var(AdobeVariable.CLIENT_ID.getVariableName(), "test-client");
			fixture.var(AdobeVariable.CLIENT_SECRET.getVariableName(), "test-secret");
			fixture.var(AdobeVariable.ACCESS_TOKEN.getVariableName(), "");
			fixture.var(AdobeVariable.OAUTH_TOKEN.getVariableName(), "");
			var app = Application.current();
			var security = app.securityContext();
			var admin = Sudo.get(() -> {
				var user = security.users().create("oauth-callback-test-admin");
				user.addRole(security.roles().find("ADOBE_ESIGN_ADMIN"));
				return user;
			});
			fixture.loginUser(admin);
			bpm.mock().element(ADMIN_SETUP.elementName("AuthSetup")).withNoAction();
			var session = ISession.current();
			long projectId = app.projects().find(CONNECTOR).id();
			String state = OAuthState.issue(session, projectId, Instant.now());

			resume(bpm, session, "test-code", null);
			resume(bpm, session, "test-code", "mismatched");
			assertThat(requests.get()).isZero();
			assertThat(AdobeVariable.ACCESS_TOKEN.getValue()).isEmpty();
			assertThat(AdobeVariable.OAUTH_TOKEN.getValue()).isEmpty();

			resume(bpm, session, "test-code", state);
			assertThat(requests.get()).isEqualTo(1);
			resume(bpm, session, "test-code", state);
			resume(bpm, session, null, OAuthState.issue(session, projectId, Instant.now()));
			assertThat(requests.get()).isEqualTo(1);
		} finally {
			provider.stop(0);
		}
	}

	private static void resume(BpmClient bpm, ISession session, String code, String state) {
		var request = bpm.start().process(ADMIN_SETUP.elementName("oauthResume.ivp"))
				.onProject(CONNECTOR).as().session(session);
		if (code != null) {
			request.withParam("code", code);
		}
		if (state != null) {
			request.withParam("state", state);
		}
		request.execute();
	}
}

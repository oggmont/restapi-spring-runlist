package com.oggmont.music.common;

import com.oggmont.music.IntegrationTest;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Differences from API-Design.md that the API test suites (test-restapi-*, docs/FINDINGS.md)
 * found on 2026-12-01, one test per finding, so they stay fixed.
 */
class DesignFindingsIT extends IntegrationTest {

	@Test
	void f01RefreshLifetimeIsRefreshExpiresIn() {
		TestUser user = newUser("f01");
		MvcTestResult result = this.mvc.post()
			.uri(API + "/auth/login")
			.contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"username": "%s", "password": "%s"}""".formatted(user.username(), SEED_PASSWORD))
			.exchange();
		assertThat(result).hasStatusOk();
		assertThat(body(result)).contains("\"refresh_expires_in\":1209600").doesNotContain("refresh_token_expires_in");
	}

	@Test
	void f02AnAccessTokenSentAsRefreshTokenIsAnInvalidGrant() {
		TestUser user = newUser("f02");
		assertThat(user.token().length()).isGreaterThan(200);
		assertThat(this.mvc.post()
			.uri(API + "/auth/refresh")
			.contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"refresh_token": "%s"}""".formatted(user.token()))).hasStatus(401)
			.bodyJson()
			.extractingPath("$.error.code")
			.isEqualTo("invalid_grant");
	}

	@Test
	void f03WrongTypePagingValuesAre400() {
		TestUser user = newUser("f03");
		for (String uri : List.of(API + "/artists?limit=abc", API + "/artists?offset=x",
				API + "/me/following/playlists?limit=abc")) {
			assertThat(this.mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, user.bearer())).as(uri)
				.hasStatus(400)
				.bodyJson()
				.extractingPath("$.error.code")
				.isEqualTo("bad_request");
		}
		assertThat(this.mvc.get().uri(API + "/artists?limit=0")).as("right type, wrong value")
			.hasStatus(422)
			.bodyJson()
			.extractingPath("$.error.code")
			.isEqualTo("validation_failed");
	}

	@Test
	void f05ARefusedCorsPreflightUsesTheEnvelope() {
		MvcTestResult result = this.mvc.options()
			.uri(API + "/artists")
			.header(HttpHeaders.ORIGIN, "https://evil.example")
			.header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET")
			.exchange();
		assertThat(result).hasStatus(403).doesNotContainHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN);
		assertThat(result).bodyJson().extractingPath("$.error.code").isEqualTo("forbidden");
	}

	@Test
	void f06TheCollaboratorListNeedsATokenFirst() {
		TestUser owner = newUser("f06");
		int publicId = createPublicPlaylist(owner.token(), "F06 public");
		int privateId = createPlaylist(owner.token(), "F06 private");
		for (int id : new int[] { publicId, privateId }) {
			assertThat(this.mvc.get().uri(API + "/playlists/{id}/collaborators", id)).hasStatus(401)
				.bodyJson()
				.extractingPath("$.error.code")
				.isEqualTo("unauthorized");
		}
		assertThat(this.mvc.get()
			.uri(API + "/playlists/{id}/collaborators", publicId)
			.header(HttpHeaders.AUTHORIZATION, owner.bearer())).hasStatusOk();
		assertThat(this.mvc.get().uri(API + "/playlists/{id}", publicId)).as("the playlist itself stays public")
			.hasStatusOk();
	}

	@Test
	void f08MyFavoritesAreOldestFirstByDefault() {
		TestUser user = newUser("f08");
		int first = createPublicPlaylist(user.token(), "c F08");
		int second = createPublicPlaylist(user.token(), "A F08");
		int third = createPublicPlaylist(user.token(), "b F08");
		List<Integer> mine = read(this.mvc.get()
			.uri(API + "/me/following/playlists")
			.header(HttpHeaders.AUTHORIZATION, user.bearer())
			.exchange(), "$.items[*].playlist.playlist_id");
		List<Integer> profile = read(this.mvc.get().uri(API + "/users/{u}/favorites", user.username()).exchange(),
				"$.items[*].playlist_id");
		assertThat(mine).containsExactly(first, second, third);
		assertThat(profile).isEqualTo(mine);
	}

	@Test
	void f09AReleaseYearThatContradictsTheDateIsRefused() {
		MvcTestResult result = createAlbum("""
				"release_date": "2003-11-17", "release_year": 1999""", primaryGenres(1));
		assertThat(result).hasStatus(422).bodyJson().satisfies((json) -> {
			json.assertThat().extractingPath("$.error.code").isEqualTo("invalid_release_year");
			json.assertThat().extractingPath("$.error.details[0].field").isEqualTo("release_year");
		});
	}

	@Test
	void f10TwoPrimaryGenresIsMultiplePrimaryGenres() {
		assertThat(createAlbum("\"release_year\": 2003", primaryGenres(2))).hasStatus(422)
			.bodyJson()
			.extractingPath("$.error.code")
			.isEqualTo("multiple_primary_genres");
		assertThat(createAlbum("\"release_year\": 2003", primaryGenres(0))).hasStatus(422)
			.bodyJson()
			.extractingPath("$.error.code")
			.isEqualTo("primary_genre_required");
	}

	/** Two genres, the first {@code primaries} of them primary. */
	private String primaryGenres(int primaries) {
		List<Integer> ids = this.jdbc.sql("SELECT genre_id FROM genre ORDER BY genre_id LIMIT 2")
			.query(Integer.class)
			.list();
		return """
				[{"genre_id": %d, "is_primary": %b}, {"genre_id": %d, "is_primary": %b}]""".formatted(ids.get(0),
				primaries >= 1, ids.get(1), primaries >= 2);
	}

	private MvcTestResult createAlbum(String dates, String genres) {
		int artistId = this.jdbc.sql("SELECT artist_id FROM artist WHERE slug = 'the-beatles'")
			.query(Integer.class)
			.single();
		return this.mvc.post()
			.uri(API + "/admin/albums")
			.header(HttpHeaders.AUTHORIZATION, bearer(adminToken()))
			.contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"title": "Findings test", "artist_id": %d, %s,
					 "artists": [{"artist_id": %d}], "genres": %s}""".formatted(artistId, dates, artistId, genres))
			.exchange();
	}

}

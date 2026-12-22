package com.yeshandev.kinematv.providers

import com.yeshandev.kinematv.model.Kind
import com.yeshandev.kinematv.model.TitleRef
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.RecordedRequest
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class TmdbDetailTest {
    private lateinit var server: MockWebServer

    @Before fun start() {
        server = MockWebServer()
        server.start()
    }

    @After fun stop() = server.close()

    private fun reply(body: String) = server.enqueue(MockResponse.Builder().code(200).body(body).build())

    private val show = """{"id":7,"name":"Show","imdb_id":null,"external_ids":{"imdb_id":"tt1234567"},
        "seasons":[{"season_number":1,"episode_count":2},{"season_number":2,"episode_count":1},{"season_number":3,"episode_count":0}]}"""

    @Test
    fun detailWithoutEpisodesIsOneRequestAndEpisodesLoadOnlyTheSeasons() = runBlocking {
        val tmdb = Tmdb({ "token" }, server.url("/"))
        val ref = TitleRef("tmdb:tv:7", Kind.Series, "Show")
        reply(show)
        val d = tmdb.detail(ref, episodes = false)!!
        assertEquals("tt1234567", d.ref.id)
        assertTrue(d.episodes.isEmpty())
        assertEquals(1, server.requestCount)

        // Seasons load in parallel, so each reply goes by path rather than by order.
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = MockResponse.Builder().code(200).body(
                when (request.url.encodedPath) {
                    "/tv/7/season/1" -> """{"episodes":[{"episode_number":1,"name":"One"},{"episode_number":2,"name":"Two"}]}"""
                    "/tv/7/season/2" -> """{"episodes":[{"episode_number":1,"name":"Three"}]}"""
                    else -> "{}"
                },
            ).build()
        }
        val episodes = tmdb.episodes(ref)
        assertEquals(setOf(1 to 1, 1 to 2, 2 to 1), episodes.map { it.season to it.episode }.toSet())
        // Two season requests; the title itself isn't asked for again, and the empty season is skipped.
        assertEquals(3, server.requestCount)
        val paths = listOf(server.takeRequest(), server.takeRequest(), server.takeRequest()).map { it.url.encodedPath }
        assertEquals("/tv/7", paths[0])
        assertEquals(setOf("/tv/7/season/1", "/tv/7/season/2"), paths.drop(1).toSet())
    }

    @Test
    fun oneSeasonIsOneRequestAndTheWholeShowLaterReusesIt() = runBlocking {
        val tmdb = Tmdb({ "token" }, server.url("/"))
        val ref = TitleRef("tmdb:tv:7", Kind.Series, "Show")
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = MockResponse.Builder().code(200).body(
                when (request.url.encodedPath) {
                    "/tv/7" -> show
                    "/tv/7/season/1" -> """{"episodes":[{"episode_number":1,"name":"One"},{"episode_number":2,"name":"Two"}]}"""
                    "/tv/7/season/2" -> """{"episodes":[{"episode_number":1,"name":"Three"}]}"""
                    else -> "{}"
                },
            ).build()
        }
        tmdb.detail(ref, episodes = false)
        val second = tmdb.episodes(ref, setOf(2))
        assertEquals(listOf(2 to 1), second.map { it.season to it.episode })
        assertEquals(listOf("/tv/7", "/tv/7/season/2"), listOf(server.takeRequest(), server.takeRequest()).map { it.url.encodedPath })

        // The whole show asks only for the season it doesn't have yet.
        val all = tmdb.episodes(ref)
        assertEquals(setOf(1 to 1, 1 to 2, 2 to 1), all.map { it.season to it.episode }.toSet())
        assertEquals(3, server.requestCount)
        assertEquals("/tv/7/season/1", server.takeRequest().url.encodedPath)
    }

    @Test
    fun theTrailerIsAnOfficialYouTubeTrailerBeforeATeaser() {
        val videos = kotlinx.serialization.json.Json.parseToJsonElement(
            """[{"site":"Vimeo","type":"Trailer","key":"abcdefghijk","official":true},
               {"site":"YouTube","type":"Teaser","key":"teaser00001","official":true},
               {"site":"YouTube","type":"Trailer","key":"fanmade0001","official":false},
               {"site":"YouTube","type":"Trailer","key":"official001","official":true},
               {"site":"YouTube","type":"Trailer","key":"bad key!","official":true}]""",
        ).let { it as kotlinx.serialization.json.JsonArray }
        assertEquals("official001", Tmdb.trailer(videos))
        assertEquals("teaser00001", Tmdb.trailer(videos.filter { it.toString().contains("Teaser") }))
        assertEquals(null, Tmdb.trailer(emptyList()))
    }

    @Test
    fun castComesInBillingOrderUpToTwelveAndOnlyWhenAsked() = runBlocking {
        val tmdb = Tmdb({ "token" }, server.url("/"))
        val ref = TitleRef("tmdb:movie:9", Kind.Movie, "Film")
        val people = (1..15).reversed().joinToString(",") { """{"name":"P$it","character":"R$it","order":$it,"profile_path":"/p$it.jpg"}""" }
        reply("""{"cast":[$people]}""")
        val cast = tmdb.cast(ref)
        assertEquals(12, cast.size)
        assertEquals("P1", cast.first().name)
        assertEquals("R1", cast.first().role)
        assertEquals("https://image.tmdb.org/t/p/w185/p1.jpg", cast.first().photo)
        assertEquals("/movie/9/credits", server.takeRequest().url.encodedPath)
    }

    @Test
    fun moreLikeThisFallsBackToSimilarWhenThereAreNoRecommendations() = runBlocking {
        val tmdb = Tmdb({ "token" }, server.url("/"))
        val ref = TitleRef("tmdb:tv:7", Kind.Series, "Show")
        reply("""{"results":[]}""")
        reply("""{"results":[{"id":8,"name":"Other","first_air_date":"2020-01-01"}]}""")
        val similar = tmdb.similar(ref)
        assertEquals(listOf("tmdb:tv:8"), similar.map { it.id })
        assertEquals(listOf("/tv/7/recommendations", "/tv/7/similar"), listOf(server.takeRequest(), server.takeRequest()).map { it.url.encodedPath })
    }

    @Test
    fun detailCarriesTheReleaseDayAndOriginalLanguage() = runBlocking {
        val tmdb = Tmdb({ "token" }, server.url("/"))
        reply("""{"id":8,"title":"Le Bossu","imdb_id":"tt7654321","release_date":"2027-02-03","original_language":"FR"}""")
        reply("""{"results":[]}""")
        val d = tmdb.detail(TitleRef("tmdb:movie:8", Kind.Movie, "Le Bossu"), episodes = false)!!
        assertEquals("2027-02-03", d.ref.released)
        assertEquals("fr", d.originalLanguage)
        assertEquals("fr", d.ownLanguage)
    }

    @Test
    fun aFilmWithNoEnglishTrailerGetsOneInItsOwnLanguage() = runBlocking {
        val tmdb = Tmdb({ "token" }, server.url("/"))
        reply("""{"id":8,"title":"Parasite","original_language":"ko","videos":{"results":[]}}""")
        reply("""{"results":[{"site":"YouTube","type":"Trailer","key":"korean00001","official":true}]}""")
        val d = tmdb.detail(TitleRef("tmdb:movie:8", Kind.Movie, "Parasite"), episodes = false)!!
        assertEquals("korean00001", d.trailer)
        val first = server.takeRequest().url
        assertEquals("en,null", first.queryParameter("include_video_language"))
        val second = server.takeRequest().url
        assertEquals("/movie/8/videos", second.encodedPath)
        assertEquals("ko,null", second.queryParameter("include_video_language"))
    }

    @Test
    fun anEnglishFilmWithNoTrailerAsksOnlyOnce() = runBlocking {
        val tmdb = Tmdb({ "token" }, server.url("/"))
        reply("""{"id":8,"title":"Film","original_language":"en","videos":{"results":[]}}""")
        assertEquals(null, tmdb.detail(TitleRef("tmdb:movie:8", Kind.Movie, "Film"), episodes = false)!!.trailer)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun aSeriesCastCoversEverySeasonMostEpisodesFirst() = runBlocking {
        val tmdb = Tmdb({ "token" }, server.url("/"))
        reply(
            """{"cast":[
              {"name":"Guest","order":0,"total_episode_count":1,"roles":[{"character":"Cop","episode_count":1}]},
              {"name":"Lead","order":3,"total_episode_count":86,"roles":[{"character":"Young Tony","episode_count":2},{"character":"Tony","episode_count":84}]},
              {"name":"Second","order":1,"total_episode_count":86,"roles":[{"character":"Carmela","episode_count":86}]}]}""",
        )
        val cast = tmdb.cast(TitleRef("tmdb:tv:7", Kind.Series, "Show"))
        assertEquals(listOf("Second", "Lead", "Guest"), cast.map { it.name })
        assertEquals("Tony", cast[1].role)
        assertEquals("/tv/7/aggregate_credits", server.takeRequest().url.encodedPath)
    }

    @Test
    fun aSeriesRuntimeFallsBackToItsLatestEpisode() {
        fun json(s: String) = kotlinx.serialization.json.Json.parseToJsonElement(s)
        assertEquals(52L, Tmdb.runtimeOf(json("""{"episode_run_time":[],"last_episode_to_air":{"runtime":52}}""")))
        assertEquals(45L, Tmdb.runtimeOf(json("""{"episode_run_time":[0,45],"last_episode_to_air":{"runtime":52}}""")))
        assertEquals(30L, Tmdb.runtimeOf(json("""{"episode_run_time":[],"last_episode_to_air":null,"next_episode_to_air":{"runtime":30}}""")))
        assertEquals(118L, Tmdb.runtimeOf(json("""{"runtime":118}""")))
        assertEquals(null, Tmdb.runtimeOf(json("""{"runtime":0,"episode_run_time":[]}""")))
    }

    @Test
    fun aScoreNeedsEnoughVotes() {
        fun json(s: String) = kotlinx.serialization.json.Json.parseToJsonElement(s)
        assertEquals(null, Tmdb.scoreOf(json("""{"vote_average":10,"vote_count":2}""")))
        assertEquals(null, Tmdb.scoreOf(json("""{"vote_average":7.5}""")))
        assertEquals(7.5, Tmdb.scoreOf(json("""{"vote_average":7.5,"vote_count":1200}""")))
        assertEquals(null, Tmdb.scoreOf(json("""{"vote_average":0,"vote_count":1200}""")))
    }

    @Test
    fun aFilmKnowsItsCollectionAndAShowHasNone() = runBlocking {
        val tmdb = Tmdb({ "token" }, server.url("/"))
        reply("""{"id":284052,"title":"Doctor Strange","original_language":"en","belongs_to_collection":{"id":618529,"name":"Doctor Strange Collection"}}""")
        val d = tmdb.detail(TitleRef("tmdb:movie:284052", Kind.Movie, "Doctor Strange"), episodes = false)!!
        assertEquals(618529L, d.collection?.id)
        assertEquals("Doctor Strange Collection", d.collection?.name)
        assertTrue(d.collection!!.isThisFilm(TitleRef("tmdb:movie:284052", Kind.Movie, "Doctor Strange")))
        reply("""{"id":7,"name":"Show","belongs_to_collection":{"id":1,"name":"Odd"}}""")
        assertEquals(null, tmdb.detail(TitleRef("tmdb:tv:7", Kind.Series, "Show"), episodes = false)!!.collection)
        reply("""{"id":9,"title":"Alone","original_language":"en","belongs_to_collection":null}""")
        assertEquals(null, tmdb.detail(TitleRef("tmdb:movie:9", Kind.Movie, "Alone"), episodes = false)!!.collection)
    }

    @Test
    fun aCollectionsFilmsComeInTheOrderTheyCameOutUndatedLast() = runBlocking {
        val tmdb = Tmdb({ "token" }, server.url("/"))
        reply(
            """{"id":618529,"name":"Doctor Strange Collection","parts":[
              {"id":3,"title":"Third","release_date":""},
              {"id":2,"title":"Multiverse of Madness","release_date":"2022-05-04"},
              {"id":1,"title":"Doctor Strange","release_date":"2016-10-25"},
              {"id":1,"title":"Doctor Strange","release_date":"2016-10-25"}]}""",
        )
        val films = tmdb.collection(618529)
        assertEquals(listOf("tmdb:movie:1", "tmdb:movie:2", "tmdb:movie:3"), films.map { it.id })
        assertEquals("/collection/618529", server.takeRequest().url.encodedPath)
    }
}

package com.yeshandev.kinematv.data

import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PhoneSetupServerTest {
    private val saved = mutableListOf<PhoneSubmission>()
    private var tv = listOf(
        KeyStatus(KeyGroup.Debrid, KeyState.Connected, "Debrid account · AllDebrid"),
        KeyStatus(KeyGroup.Tmdb, KeyState.NotSet),
        KeyStatus(KeyGroup.OpenSubtitles, KeyState.NotSet),
    )
    private val restored = mutableListOf<String>()
    private lateinit var server: PhoneSetupServer
    private val http = OkHttpClient()

    @Before fun start() {
        server = PhoneSetupServer(
            statuses = { tv },
            service = { DebridService.AllDebrid },
            hasKey = { it != DebridService.TorBox },
            onSave = { submission ->
                saved += submission
                tv = tv.map { if (it.group == KeyGroup.Tmdb) it.copy(state = KeyState.Failed, detail = "Invalid token") else it }
                tv
            },
            backup = { """{"name":"é"}""" },
            onRestore = { file ->
                restored += file
                if (file == "{bad") RestoreResult(false, "This file isn't <one>.") else RestoreResult(true, "2 titles added.")
            },
        ).start()
    }

    @After fun stop() = server.stop()

    private fun url(path: String = server.code) = "http://127.0.0.1:${server.port}/$path"

    private fun post(vararg fields: Pair<String, String>): String {
        val form = FormBody.Builder().apply { fields.forEach { (k, v) -> add(k, v) } }.build()
        return http.newCall(Request.Builder().url(url()).post(form).build()).execute().use {
            assertEquals(200, it.code)
            it.body.string()
        }
    }

    @Test fun pageShowsEachKeyAndWhatTheTvHas() {
        http.newCall(Request.Builder().url(url()).build()).execute().use {
            assertEquals(200, it.code)
            assertEquals("no-store", it.header("Cache-Control"))
            val html = it.body.string()
            assertTrue(html.contains("1 of 3 set on the TV"))
            assertTrue(html.contains("AllDebrid saved"))
            assertTrue(html.contains("value=\"AllDebrid\" checked"))
            assertTrue(html.contains("name=\"debrid_key\""))
            assertTrue(html.contains("name=\"opensubtitles_password\""))
        }
    }

    @Test fun anyOtherPathIsNotFound() {
        http.newCall(Request.Builder().url(url("wrong")).build()).execute().use { assertEquals(404, it.code) }
        assertTrue(saved.isEmpty())
    }

    @Test fun theDebridFieldBelongsToTheChosenServiceAndEmptyFieldsAreLeftOut() {
        val html = post("service" to "RealDebrid", "debrid_key" to "  abc+123/= ", "tmdb" to "tok", "opensubtitles_key" to "")
        assertEquals(
            listOf(PhoneSubmission(DebridService.RealDebrid, mapOf(Secret.RealDebrid to "abc+123/=", Secret.Tmdb to "tok"))),
            saved,
        )
        assertTrue(html.contains("didn&#39;t work") || html.contains("didn't work"))
        assertTrue(html.contains("Invalid token"))
    }

    @Test fun aTorBoxKeyIsSavedAsTheTorBoxKey() {
        post("service" to "TorBox", "debrid_key" to "tb-key")
        assertEquals(listOf(PhoneSubmission(DebridService.TorBox, mapOf(Secret.TorBox to "tb-key"))), saved)
    }

    @Test fun nothingFilledInAsksForAKeyWithoutSaving() {
        val html = post("service" to "AllDebrid", "debrid_key" to "")
        assertTrue(saved.isEmpty())
        assertTrue(html.contains("Paste a key first"))
    }

    @Test fun pickingAServiceWithNoKeyAsksForItsKey() {
        val html = post("service" to "TorBox")
        assertTrue(saved.isEmpty())
        assertTrue(html.contains("Paste a key first"))
    }

    @Test fun aFileThatIsNoBackupIsRefusedUnread() {
        val (code, page) = upload(ByteArray(1_000_000) { (it % 251).toByte() })
        assertEquals(200, code)
        assertTrue(page.contains("a Filora backup"))
        assertTrue(restored.isEmpty())
    }

    @Test fun pickingTheOtherServiceAloneIsSent() {
        post("service" to "RealDebrid")
        assertEquals(listOf(PhoneSubmission(DebridService.RealDebrid, emptyMap())), saved)
    }

    @Test fun pageIsServedWithAStrictContentPolicy() {
        http.newCall(Request.Builder().url(url()).build()).execute().use {
            assertEquals("nosniff", it.header("X-Content-Type-Options"))
            assertEquals("no-referrer", it.header("Referrer-Policy"))
            assertTrue(it.header("Content-Security-Policy").orEmpty().contains("default-src 'none'"))
        }
    }

    @Test fun aBrokenFormIsRefusedAndTheServerKeepsWorking() {
        val failures = mutableListOf<Throwable>()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, e -> synchronized(failures) { failures += e } }
        try {
            val form = "debrid_key=%zz".toRequestBody("application/x-www-form-urlencoded".toMediaType())
            http.newCall(Request.Builder().url(url()).post(form).build()).execute().use { assertEquals(400, it.code) }
            // A connection that closes mid-request must not end a worker either.
            java.net.Socket("127.0.0.1", server.port).use { it.getOutputStream().write("GET /".toByteArray()) }
            http.newCall(Request.Builder().url(url()).build()).execute().use { assertEquals(200, it.code) }
            assertTrue(saved.isEmpty())
            assertTrue(failures.isEmpty())
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(previous)
        }
    }

    private fun upload(content: ByteArray, path: String = "${server.code}/restore"): Pair<Int, String> {
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("file", "b.json", content.toRequestBody("application/json".toMediaType())).build()
        return http.newCall(Request.Builder().url(url(path)).post(body).build()).execute().use { it.code to it.body.string() }
    }

    @Test fun theBackupDownloadsAsAFile() {
        http.newCall(Request.Builder().url(url("${server.code}/backup")).build()).execute().use {
            assertEquals(200, it.code)
            assertTrue(it.header("Content-Disposition").orEmpty().matches(Regex("attachment; filename=\"filora-backup-\\d{4}-\\d\\d-\\d\\d\\.json\"")))
            assertEquals("no-store", it.header("Cache-Control"))
            assertEquals("""{"name":"é"}""", it.body.string())
        }
    }

    @Test fun anUploadedFileArrivesUnchanged() {
        val file = "{\"a\":\"é\r\n--x\r\n\r\n\"}\r\n" + "y".repeat(300_000)
        val (code, html) = upload(file.toByteArray())
        assertEquals(200, code)
        assertEquals(listOf(file), restored)
        assertTrue(html.contains("Restored to your TV") && html.contains("2 titles added."))
        val refused = upload("{bad".toByteArray()).second
        assertTrue(refused.contains("Couldn't restore") && refused.contains("&lt;one&gt;"))
    }

    @Test fun noFileOrACutOffOneIsNotRestored() {
        assertTrue(upload(ByteArray(0)).second.contains("Choose a backup file first"))
        val plain = "x=1".toRequestBody("application/x-www-form-urlencoded".toMediaType())
        http.newCall(Request.Builder().url(url("${server.code}/restore")).post(plain).build()).execute().use {
            assertTrue(it.body.string().contains("didn't arrive in full"))
        }
        assertTrue(restored.isEmpty())
    }

    @Test fun backupAndRestoreNeedTheCodeToo() {
        http.newCall(Request.Builder().url(url("wrong/backup")).build()).execute().use { assertEquals(404, it.code) }
        http.newCall(Request.Builder().url(url("${server.code}/other")).build()).execute().use { assertEquals(404, it.code) }
        http.newCall(Request.Builder().url(url("${server.code}/restore")).build()).execute().use { assertEquals(405, it.code) }
        assertEquals(404, upload("{}".toByteArray(), "wrong/restore").first)
        assertTrue(restored.isEmpty())
    }

    @Test fun textFromTheTvIsEscaped() {
        assertFalse(PhonePage.escape("<b>\"x\"&").contains('<'))
        assertEquals(mapOf("a" to "b c", "d" to "é&"), PhoneSetupServer.parseForm("a=b+c&d=%C3%A9%26"))
    }
}

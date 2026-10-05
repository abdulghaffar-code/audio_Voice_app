package com.classrecorder.uploader.drive

import android.accounts.Account
import android.content.Context
import com.classrecorder.uploader.app
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

class AuthorizationNeeded : IOException("Google Drive authorization expired. Reconnect your Google account in Settings.")
class DriveError(val code: Int, val retryable: Boolean, message: String) : IOException(message)
data class ChunkResult(val complete: Boolean, val offset: Long)
data class DriveFolder(val id: String, val name: String)

class DriveService(private val context: Context) {
    companion object { const val SCOPE = "https://www.googleapis.com/auth/drive.file"; const val API = "https://www.googleapis.com/drive/v3" }
    private val client = OkHttpClient.Builder().connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS).writeTimeout(90, TimeUnit.SECONDS).callTimeout(120, TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).build()
    fun authorizationRequest(email: String = ""): AuthorizationRequest {
        val builder = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(SCOPE)))
        if (email.isNotBlank()) builder.setAccount(Account(email, "com.google"))
        return builder.build()
    }
    suspend fun token(): String {
        val settings = context.app.settings.value
        if (!settings.connected || settings.email.isEmpty()) throw AuthorizationNeeded()
        val result = Identity.getAuthorizationClient(context).authorize(authorizationRequest(settings.email)).await()
        if (result.hasResolution()) throw AuthorizationNeeded()
        return result.accessToken ?: throw AuthorizationNeeded()
    }
    suspend fun invalidate(token: String) {
        Identity.getAuthorizationClient(context).clearToken(ClearTokenRequest.builder().setToken(token).build()).await()
    }
    private fun request(url: String, token: String) = Request.Builder().url(url).header("Authorization", "Bearer $token")
    private fun jsonBody(value: JSONObject) = value.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
    private fun checkResponse(response: Response) {
        if (response.isSuccessful) return
        if (response.code == 401) throw AuthorizationNeeded()
        val text = response.body?.string().orEmpty()
        val reason = runCatching { JSONObject(text).getJSONObject("error").getString("message") }.getOrDefault("Google Drive request failed")
        val retryable = response.code == 429 || response.code >= 500 || (response.code == 403 && (text.contains("rateLimitExceeded") || text.contains("userRateLimitExceeded")))
        throw DriveError(response.code, retryable, "$reason (HTTP ${response.code})")
    }
    private suspend fun json(req: Request): JSONObject = withContext(Dispatchers.IO) {
        client.newCall(req).execute().use { r -> checkResponse(r); JSONObject(r.body?.string() ?: "{}") }
    }
    suspend fun identity(token: String): Pair<String, String> {
        val user = json(request("$API/about?fields=user(emailAddress,displayName)", token).build()).getJSONObject("user")
        return user.getString("emailAddress") to user.optString("displayName", "Student")
    }
    private fun escape(value: String) = value.replace("\\", "\\\\").replace("'", "\\'")
    suspend fun folders(token: String, parent: String? = null): List<DriveFolder> {
        val result = mutableListOf<DriveFolder>(); var page: String? = null
        do {
            val query = "mimeType = 'application/vnd.google-apps.folder' and trashed = false" + (parent?.let { " and '${escape(it)}' in parents" } ?: "")
            val url = HttpUrl.Builder().scheme("https").host("www.googleapis.com").addPathSegments("drive/v3/files")
                .addQueryParameter("q", query).addQueryParameter("fields", "nextPageToken,files(id,name)")
                .addQueryParameter("pageSize", "1000").apply { page?.let { addQueryParameter("pageToken", it) } }.build()
            val data = json(request(url.toString(), token).build()); val files = data.getJSONArray("files")
            for (i in 0 until files.length()) { val f = files.getJSONObject(i); result.add(DriveFolder(f.getString("id"), f.getString("name"))) }
            page = data.optString("nextPageToken").takeIf { it.isNotEmpty() }
        } while (page != null)
        return result
    }
    suspend fun findOrCreatePath(token: String, path: String): String {
        val names = path.split('/').map { it.trim() }.filter { it.isNotEmpty() }
        require(names.isNotEmpty()) { "Enter a Drive folder path." }
        var parent = "root"
        for (name in names) {
            val existing = folders(token, parent).firstOrNull { it.name == name }
            parent = existing?.id ?: json(request("$API/files?fields=id", token).post(jsonBody(JSONObject()
                .put("name", name).put("mimeType", "application/vnd.google-apps.folder").put("parents", JSONArray().put(parent)))).build()).getString("id")
        }
        return parent
    }
    suspend fun generateId(token: String): String = json(request("$API/files/generateIds?count=1&space=drive&type=files", token).build()).getJSONArray("ids").getString(0)
    suspend fun exists(token: String, id: String, expectedSize: Long): Boolean = withContext(Dispatchers.IO) {
        client.newCall(request("$API/files/$id?fields=id,size,trashed", token).build()).execute().use { r ->
            if (r.code == 404) return@withContext false
            checkResponse(r)
            val data = JSONObject(r.body!!.string())
            if (data.optBoolean("trashed")) throw DriveError(410, false, "The uploaded file was moved to Drive trash. Restore it in Drive.")
            data.optString("size").toLongOrNull() == expectedSize
        }
    }
    suspend fun startSession(token: String, id: String, name: String, folder: String, mime: String, size: Long): String = withContext(Dispatchers.IO) {
        val metadata = JSONObject().put("id", id).put("name", name).put("parents", JSONArray().put(folder))
        val req = request("https://www.googleapis.com/upload/drive/v3/files?uploadType=resumable&fields=id,size", token)
            .header("X-Upload-Content-Type", mime).header("X-Upload-Content-Length", size.toString()).post(jsonBody(metadata)).build()
        client.newCall(req).execute().use { r -> checkResponse(r); r.header("Location") ?: throw IOException("Drive did not return an upload session.") }
    }
    suspend fun chunk(token: String, session: String, size: Long, offset: Long, bytes: ByteArray?): ChunkResult = withContext(Dispatchers.IO) {
        // Never attach a bearer token to a session URL on an unexpected host.
        val uri = java.net.URI(session)
        require(uri.scheme == "https" && uri.host == "www.googleapis.com") { "Invalid Drive upload session." }
        val range = if (bytes == null) "bytes */$size" else "bytes $offset-${offset + bytes.size - 1}/$size"
        val req = request(session, token).header("Content-Range", range)
            .put((bytes ?: byteArrayOf()).toRequestBody("application/octet-stream".toMediaType())).build()
        client.newCall(req).execute().use { r ->
            if (r.code == 308) return@withContext ChunkResult(false, UploadProtocol.nextOffset(r.header("Range"), size))
            checkResponse(r)
            ChunkResult(true, size)
        }
    }
}

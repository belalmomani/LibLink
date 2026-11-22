package com.liblink.app.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

class GitHubException(val code: Int, message: String) : Exception(message)

// عميل بسيط لـ GitHub Actions عبر REST (بدون مكتبات إضافية)
class GitHubApi(private val token: String) {

    data class Run(
        val id: Long, val number: Int, val status: String, val conclusion: String?,
        val url: String, val branch: String, val createdAt: String,
        val sha: String = "", val message: String = ""
    )

    data class Job(val id: Long, val name: String, val conclusion: String?, val failedStep: String?)

    data class Artifact(val id: Long, val name: String, val size: Long, val expired: Boolean, val downloadUrl: String)

    // مستودع أُنشئ على GitHub
    data class RepoInfo(val fullName: String, val cloneUrl: String, val htmlUrl: String, val defaultBranch: String)

    data class FileChange(val name: String, val status: String, val add: Int, val del: Int)

    // مقارنة بين commitين: رسائل الـ commits والملفات التي تغيّرت
    data class Compare(val commits: List<String>, val totalCommits: Int, val files: List<FileChange>)

    // نتيجة قراءة سجل المهمة الفاشلة: المهمة والخطوة وأهم سطور الخطأ
    data class FailureReport(val job: String?, val step: String?, val lines: List<String>)

    private fun open(url: String, method: String = "GET", auth: Boolean = true): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 15_000
        c.readTimeout = 60_000
        c.instanceFollowRedirects = false // نتعامل مع التحويل يدويًا حتى لا يُرسل الـ Token لخادم آخر
        c.setRequestProperty("Accept", "application/vnd.github+json")
        c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        c.setRequestProperty("User-Agent", "LibLink")
        if (auth) c.setRequestProperty("Authorization", "Bearer $token")
        return c
    }

    private fun check(c: HttpURLConnection) {
        val code = c.responseCode
        if (code in 200..299 || code == 302) return
        val body = runCatching { c.errorStream?.bufferedReader()?.readText() ?: "" }.getOrDefault("")
        // الرسالة مع تفاصيل errors (مثل: name already exists on this account)
        val msg = runCatching {
            val o = JSONObject(body)
            val sb = StringBuilder(o.optString("message"))
            val errs = o.optJSONArray("errors")
            if (errs != null) for (i in 0 until errs.length()) {
                val e = errs.opt(i)
                val m = if (e is JSONObject) e.optString("message") else e.toString()
                if (m.isNotBlank()) sb.append(" — ").append(m)
            }
            sb.toString()
        }.getOrDefault("")
        throw GitHubException(code, msg)
    }

    private fun getJson(url: String): JSONObject {
        val c = open(url)
        try {
            check(c)
            return JSONObject(c.inputStream.bufferedReader().readText())
        } finally { c.disconnect() }
    }

    // مستودع في قائمة حساب (للعرض والاستنساخ)
    data class RepoItem(
        val name: String, val fullName: String, val cloneUrl: String,
        val isPrivate: Boolean, val description: String, val updatedAt: String
    )

    private fun getArray(url: String): JSONArray {
        val c = open(url)
        try {
            check(c)
            return JSONArray(c.inputStream.bufferedReader().readText())
        } finally { c.disconnect() }
    }

    // اسم المستخدم (login) صاحب الـ Token: للتحقق من الـ Token عند إضافة حساب
    suspend fun login(): String = withContext(Dispatchers.IO) {
        getJson("https://api.github.com/user").optString("login")
    }

    // بيانات الحساب صاحب الـ Token: الاسم والإيميل تُقرأ تلقائيًا (الإيميل الأساسي إن سمحت صلاحية Token، وإلا العام، وإلا عنوان GitHub الخاص)
    data class Profile(val login: String, val name: String, val email: String)

    suspend fun profile(): Profile = withContext(Dispatchers.IO) {
        val u = getJson("https://api.github.com/user")
        val login = u.optString("login")
        var email = u.optString("email").takeIf { it.isNotBlank() && it != "null" }.orEmpty()
        if (email.isBlank()) {
            try {
                val arr = getArray("https://api.github.com/user/emails")
                for (i in 0 until arr.length()) { val e = arr.getJSONObject(i); if (e.optBoolean("primary") && e.optBoolean("verified")) { email = e.optString("email"); break } }
            } catch (_: Exception) { /* بدون صلاحية user:email */ }
        }
        if (email.isBlank()) email = u.optLong("id").toString() + "+" + login + "@users.noreply.github.com"
        Profile(login, u.optString("name").takeIf { it.isNotBlank() && it != "null" } ?: login, email)
    }

    // كل المستودعات التي يصل إليها هذا الحساب (قراءة فقط، بترقيم الصفحات حتى 1000 مستودع)
    suspend fun repos(): List<RepoItem> = withContext(Dispatchers.IO) {
        val out = ArrayList<RepoItem>()
        for (page in 1..10) {
            val arr = getArray(
                "https://api.github.com/user/repos?per_page=100&page=$page&sort=updated" +
                    "&affiliation=owner,collaborator,organization_member"
            )
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(RepoItem(
                    o.optString("name"), o.optString("full_name"), o.optString("clone_url"),
                    o.optBoolean("private"), o.optString("description", "").let { if (it == "null") "" else it },
                    o.optString("updated_at")
                ))
            }
            if (arr.length() < 100) break
        }
        out
    }

    // تشغيل الـ workflow يدويًا (يتطلب workflow_dispatch وصلاحية workflow للـ Token)
    suspend fun dispatch(owner: String, repo: String, workflow: String, ref: String) = withContext(Dispatchers.IO) {
        val c = open("https://api.github.com/repos/$owner/$repo/actions/workflows/$workflow/dispatches", "POST")
        try {
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(JSONObject().put("ref", ref).toString().toByteArray()) }
            check(c)
        } finally { c.disconnect() }
    }

    suspend fun runs(owner: String, repo: String, workflow: String, perPage: Int = 5): List<Run> = withContext(Dispatchers.IO) {
        val j = getJson("https://api.github.com/repos/$owner/$repo/actions/workflows/$workflow/runs?per_page=$perPage")
        val arr = j.optJSONArray("workflow_runs") ?: return@withContext emptyList()
        (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Run(
                o.getLong("id"), o.optInt("run_number"), o.optString("status"),
                if (o.isNull("conclusion")) null else o.optString("conclusion"),
                o.optString("html_url"), o.optString("head_branch"), o.optString("created_at"),
                o.optString("head_sha"),
                o.optJSONObject("head_commit")?.optString("message")?.lineSequence()?.firstOrNull().orEmpty()
            )
        }
    }

    suspend fun artifacts(owner: String, repo: String, runId: Long): List<Artifact> = withContext(Dispatchers.IO) {
        val j = getJson("https://api.github.com/repos/$owner/$repo/actions/runs/$runId/artifacts")
        val arr = j.optJSONArray("artifacts") ?: return@withContext emptyList()
        (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Artifact(o.getLong("id"), o.optString("name"), o.optLong("size_in_bytes"),
                o.optBoolean("expired"), o.optString("archive_download_url"))
        }
    }

    // تنزيل ملف الـ artifact (zip) ثم استخراج أول APK منه
    suspend fun downloadApk(art: Artifact, zipFile: File, apkFile: File): File = withContext(Dispatchers.IO) {
        var c = open(art.downloadUrl)
        try {
            check(c)
            val stream = if (c.responseCode == 302) {
                val loc = c.getHeaderField("Location") ?: throw GitHubException(0, "no redirect")
                c.disconnect()
                c = open(loc, auth = false) // الرابط الموقّع لا يحتاج Token
                check(c)
                c.inputStream
            } else c.inputStream
            stream.use { input -> zipFile.outputStream().use { input.copyTo(it) } }
        } finally { c.disconnect() }

        var found = false
        ZipInputStream(zipFile.inputStream()).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                if (!e.isDirectory && e.name.endsWith(".apk")) {
                    apkFile.outputStream().use { z.copyTo(it) }
                    found = true
                    break
                }
            }
        }
        zipFile.delete()
        if (!found) throw GitHubException(0, "NO_APK")
        apkFile
    }

    suspend fun compare(owner: String, repo: String, base: String, head: String): Compare = withContext(Dispatchers.IO) {
        val j = getJson("https://api.github.com/repos/$owner/$repo/compare/$base...$head")
        val cs = j.optJSONArray("commits")
        val fs = j.optJSONArray("files")
        Compare(
            (0 until (cs?.length() ?: 0)).map {
                cs!!.getJSONObject(it).optJSONObject("commit")?.optString("message").orEmpty().lineSequence().firstOrNull().orEmpty()
            },
            j.optInt("total_commits", cs?.length() ?: 0),
            (0 until (fs?.length() ?: 0)).map {
                val o = fs!!.getJSONObject(it)
                FileChange(o.optString("filename"), o.optString("status"), o.optInt("additions"), o.optInt("deletions"))
            }
        )
    }

    // إنشاء مستودع جديد في حسابك (أو في منظمة إن حددتها). يتطلب صلاحية repo للـ Token
    suspend fun createRepo(name: String, description: String, isPrivate: Boolean, org: String): RepoInfo =
        withContext(Dispatchers.IO) {
            val url = if (org.isBlank()) "https://api.github.com/user/repos"
            else "https://api.github.com/orgs/${org.trim()}/repos"
            val c = open(url, "POST")
            try {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                val body = JSONObject().put("name", name).put("private", isPrivate).put("auto_init", false)
                if (description.isNotBlank()) body.put("description", description)
                c.outputStream.use { it.write(body.toString().toByteArray()) }
                check(c)
                val j = JSONObject(c.inputStream.bufferedReader().readText())
                RepoInfo(j.optString("full_name"), j.optString("clone_url"), j.optString("html_url"), j.optString("default_branch", "main"))
            } finally { c.disconnect() }
        }

    suspend fun jobs(owner: String, repo: String, runId: Long): List<Job> = withContext(Dispatchers.IO) {
        val j = getJson("https://api.github.com/repos/$owner/$repo/actions/runs/$runId/jobs")
        val arr = j.optJSONArray("jobs") ?: return@withContext emptyList()
        (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Job(o.getLong("id"), o.optString("name"),
                if (o.isNull("conclusion")) null else o.optString("conclusion"), failedStepOf(o))
        }
    }

    // اسم أول خطوة فشلت داخل المهمة (مثل: Build debug APK)
    private fun failedStepOf(job: JSONObject): String? {
        val steps = job.optJSONArray("steps") ?: return null
        for (i in 0 until steps.length()) {
            val st = steps.getJSONObject(i)
            if (st.optString("conclusion") == "failure") return st.optString("name")
        }
        return null
    }

    // تقرير الفشل: المهمة الفاشلة وخطوتها وأهم سطور الخطأ من سجلها (بدون تنزيل السجل كاملًا)
    suspend fun failureReport(owner: String, repo: String, runId: Long): FailureReport = withContext(Dispatchers.IO) {
        val job = jobs(owner, repo, runId).firstOrNull { it.conclusion == "failure" }
            ?: return@withContext FailureReport(null, null, emptyList())
        FailureReport(job.name, job.failedStep, readJobErrors(owner, repo, job.id))
    }

    private fun readJobErrors(owner: String, repo: String, jobId: Long): List<String> {
        var c = open("https://api.github.com/repos/$owner/$repo/actions/jobs/$jobId/logs")
        try {
            check(c)
            val stream = if (c.responseCode == 302) {
                val loc = c.getHeaderField("Location") ?: return emptyList()
                c.disconnect()
                c = open(loc, auth = false) // الرابط الموقّع لا يحتاج Token
                check(c)
                c.inputStream
            } else c.inputStream
            return extractErrorLines(stream.bufferedReader().lineSequence())
        } finally { c.disconnect() }
    }

    private val errorRegex = Regex(
        "(^e: |error:|\\bERROR\\b|FAILED|What went wrong|Execution failed|Unresolved reference|" +
            "Could not resolve|Could not find|Caused by|BUILD FAILED|##\\[error\\]|OutOfMemory|Java heap|" +
            "Duplicate (class|resources|entry)|Manifest merger|No files were found|Unsupported class file|" +
            "google-services|No matching client|AAPT|resource linking|was not found|not found in root project|" +
            "Keystore|SDK location|Unable to resolve action|Resource not accessible)", RegexOption.IGNORE_CASE
    )
    private val timeRegex = Regex("^\\d{4}-\\d{2}-\\d{2}T[\\d:.]+Z ")

    private fun extractErrorLines(lines: Sequence<String>): List<String> {
        val kept = LinkedHashSet<String>()
        val tail = ArrayDeque<String>()
        var extra = 0
        for (raw in lines) {
            val line = raw.replace(timeRegex, "").trim()
            if (line.isEmpty()) continue
            tail.addLast(line)
            if (tail.size > 40) tail.removeFirst()
            if (errorRegex.containsMatchIn(line)) {
                kept.add(line.take(300))
                // بعد "What went wrong" يأتي سبب الفشل في الأسطر التالية
                if (line.contains("went wrong", true) || line.contains("Execution failed", true)) extra = 3
            } else if (extra > 0) {
                kept.add(line.take(300)); extra--
            }
            if (kept.size >= 80) break
        }
        return if (kept.isEmpty()) tail.toList() else kept.toList()
    }

    // ---------- إدارة Actions ----------

    data class Workflow(val id: Long, val name: String, val path: String, val state: String)

    suspend fun workflows(owner: String, repo: String): List<Workflow> = withContext(Dispatchers.IO) {
        val arr = getJson("https://api.github.com/repos/$owner/$repo/actions/workflows?per_page=100").optJSONArray("workflows")
            ?: return@withContext emptyList()
        (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Workflow(o.getLong("id"), o.optString("name"), o.optString("path"), o.optString("state"))
        }
    }

    // طلب بدون جسم يرجع رمز الاستجابة
    private fun send(url: String, method: String): Int {
        val c = open(url, method)
        try {
            if (method == "POST" || method == "PUT") {
                c.doOutput = true
                c.setRequestProperty("Content-Length", "0")
            }
            check(c)
            return c.responseCode
        } finally { c.disconnect() }
    }

    suspend fun setWorkflowEnabled(owner: String, repo: String, id: Long, enabled: Boolean) = withContext(Dispatchers.IO) {
        send("https://api.github.com/repos/$owner/$repo/actions/workflows/$id/" + if (enabled) "enable" else "disable", "PUT"); Unit
    }

    // آخر التشغيلات لكل الـ workflows. status اختياري (completed / in_progress / queued)
    suspend fun repoRuns(owner: String, repo: String, perPage: Int = 30, page: Int = 1, status: String? = null): List<Run> = withContext(Dispatchers.IO) {
        val q = "per_page=$perPage&page=$page" + (if (status != null) "&status=$status" else "")
        val arr = getJson("https://api.github.com/repos/$owner/$repo/actions/runs?$q").optJSONArray("workflow_runs")
            ?: return@withContext emptyList()
        (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Run(
                o.getLong("id"), o.optInt("run_number"), o.optString("status"),
                if (o.isNull("conclusion")) null else o.optString("conclusion"),
                o.optString("html_url"), o.optString("head_branch"), o.optString("created_at"),
                o.optString("head_sha"),
                o.optString("name") + " · " + (o.optJSONObject("head_commit")?.optString("message")?.lineSequence()?.firstOrNull().orEmpty())
            )
        }
    }

    suspend fun rerun(owner: String, repo: String, runId: Long, failedOnly: Boolean) = withContext(Dispatchers.IO) {
        send("https://api.github.com/repos/$owner/$repo/actions/runs/$runId/" + if (failedOnly) "rerun-failed-jobs" else "rerun", "POST"); Unit
    }

    suspend fun cancelRun(owner: String, repo: String, runId: Long) = withContext(Dispatchers.IO) {
        send("https://api.github.com/repos/$owner/$repo/actions/runs/$runId/cancel", "POST"); Unit
    }

    suspend fun deleteRun(owner: String, repo: String, runId: Long) = withContext(Dispatchers.IO) {
        send("https://api.github.com/repos/$owner/$repo/actions/runs/$runId", "DELETE"); Unit
    }

    companion object {
        // https://github.com/user/repo.git أو git@github.com:user/repo.git ← (user, repo)
        fun parse(url: String): Pair<String, String>? {
            val m = Regex("github\\.com[:/]+([^/\\s]+)/([^/\\s]+?)(?:\\.git)?/?$").find(url.trim()) ?: return null
            return m.groupValues[1] to m.groupValues[2]
        }
    }
}

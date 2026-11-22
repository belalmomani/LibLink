package com.liblink.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.liblink.app.R
import com.liblink.app.data.Project
import com.liblink.app.data.ProjectRepository
import com.liblink.app.network.GitHubApi
import com.liblink.app.network.GitHubException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant

// إدارة GitHub Actions لمشروع: تشغيل/تفعيل/تعطيل الـ workflows، إعادة/إلغاء/حذف التشغيلات
@Composable
fun ActionsScreen(project: Project, repo: ProjectRepository, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val api = remember { GitHubApi(repo.credentials().token) }
    val remote = GitHubApi.parse((repo.find(project.id) ?: project).remoteUrl)

    var workflows by remember { mutableStateOf<List<GitHubApi.Workflow>>(emptyList()) }
    var runs by remember { mutableStateOf<List<GitHubApi.Run>>(emptyList()) }
    var busy by remember { mutableStateOf(true) }
    var msg by remember { mutableStateOf("") }
    var ref by remember { mutableStateOf("main") }
    var days by remember { mutableStateOf("30") }
    var tick by remember { mutableIntStateOf(0) }
    var confirmRun by remember { mutableStateOf<GitHubApi.Run?>(null) }
    var confirmOld by remember { mutableStateOf<List<GitHubApi.Run>?>(null) }

    fun fail(e: Exception) { msg = ctx.getString(R.string.error_prefix, e.message ?: e.toString()) }

    LaunchedEffect(tick) {
        if (remote == null) { busy = false; return@LaunchedEffect }
        busy = true
        try {
            workflows = api.workflows(remote.first, remote.second)
            runs = api.repoRuns(remote.first, remote.second, 30)
        } catch (e: Exception) { fail(e) }
        busy = false
    }

    fun act(ok: String, block: suspend () -> Unit) {
        scope.launch {
            try { block(); msg = ok; tick++ } catch (e: Exception) { fail(e) }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { AppBar(stringResource(R.string.act_title), onBack) }
    ) { pad ->
        Column(
            Modifier.padding(pad).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (remote == null) {
                Text(stringResource(R.string.act_no_remote), color = MaterialTheme.colorScheme.error)
                return@Column
            }
            Busy(busy)
            if (msg.isNotBlank()) Text(msg, color = MaterialTheme.colorScheme.primary)

            // ---- Workflows
            StepCard(stringResource(R.string.act_workflows), stringResource(R.string.act_workflows_d)) {
                OutlinedTextField(ref, { ref = it }, label = { Text(stringResource(R.string.act_branch)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                if (workflows.isEmpty() && !busy) Text(stringResource(R.string.act_no_workflows), style = MaterialTheme.typography.bodySmall)
                workflows.forEach { w ->
                    val enabled = w.state == "active"
                    Text(w.name, style = MaterialTheme.typography.titleSmall)
                    Text(w.path + " · " + stringResource(if (enabled) R.string.act_enabled else R.string.act_disabled),
                        style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.act_run_h), style = MaterialTheme.typography.bodySmall)
                    Button({
                        act(ctx.getString(R.string.act_requested)) { api.dispatch(remote.first, remote.second, w.id.toString(), ref.trim()) }
                    }, enabled = enabled && ref.isNotBlank() && !busy) { Text(stringResource(R.string.act_run)) }
                    Text(stringResource(if (enabled) R.string.act_disable_h else R.string.act_enable_h), style = MaterialTheme.typography.bodySmall)
                    OutlinedButton({
                        act(ctx.getString(R.string.act_done)) { api.setWorkflowEnabled(remote.first, remote.second, w.id, !enabled) }
                    }, enabled = !busy) { Text(stringResource(if (enabled) R.string.act_disable else R.string.act_enable)) }
                    HorizontalDivider()
                }
            }

            // ---- حذف التشغيلات القديمة
            StepCard(stringResource(R.string.act_old), stringResource(R.string.act_old_h)) {
                OutlinedTextField(days, { days = it.filter { c -> c.isDigit() }.take(4) },
                    label = { Text(stringResource(R.string.act_days)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedButton({
                    val d = days.toLongOrNull() ?: 0L
                    if (d < 1) { msg = ctx.getString(R.string.act_days_bad); return@OutlinedButton }
                    scope.launch {
                        busy = true
                        try {
                            val cutoff = Instant.now().minusSeconds(d * 86400)
                            val old = ArrayList<GitHubApi.Run>()
                            for (page in 1..5) {
                                val batch = api.repoRuns(remote.first, remote.second, 100, page, "completed")
                                old.addAll(batch.filter { runCatching { Instant.parse(it.createdAt).isBefore(cutoff) }.getOrDefault(false) })
                                if (batch.size < 100) break
                            }
                            if (old.isEmpty()) msg = ctx.getString(R.string.act_none_old) else confirmOld = old
                        } catch (e: Exception) { fail(e) }
                        busy = false
                    }
                }, enabled = !busy) { Text(stringResource(R.string.act_old_btn)) }
            }

            // ---- آخر التشغيلات
            StepCard(stringResource(R.string.act_runs)) {
                if (runs.isEmpty() && !busy) Text(stringResource(R.string.act_no_runs), style = MaterialTheme.typography.bodySmall)
                runs.forEach { r ->
                    val running = r.status != "completed"
                    val failed = r.conclusion == "failure" || r.conclusion == "cancelled" || r.conclusion == "timed_out"
                    Text("#${r.number}  " + (if (running) r.status else r.conclusion ?: r.status) + "  ·  " + r.branch,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (r.conclusion == "failure") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                    Text(r.message.trim().take(100) + "  ·  " + r.createdAt.replace("T", " ").removeSuffix("Z"),
                        style = MaterialTheme.typography.bodySmall)
                    if (running) {
                        Text(stringResource(R.string.act_cancel_h), style = MaterialTheme.typography.bodySmall)
                        OutlinedButton({
                            act(ctx.getString(R.string.act_requested)) { api.cancelRun(remote.first, remote.second, r.id) }
                        }, enabled = !busy) { Text(stringResource(R.string.act_cancel)) }
                    } else {
                        Text(stringResource(R.string.act_rerun_h), style = MaterialTheme.typography.bodySmall)
                        OutlinedButton({
                            act(ctx.getString(R.string.act_requested)) { api.rerun(remote.first, remote.second, r.id, false) }
                        }, enabled = !busy) { Text(stringResource(R.string.act_rerun)) }
                        if (failed) {
                            Text(stringResource(R.string.act_rerun_failed_h), style = MaterialTheme.typography.bodySmall)
                            OutlinedButton({
                                act(ctx.getString(R.string.act_requested)) { api.rerun(remote.first, remote.second, r.id, true) }
                            }, enabled = !busy) { Text(stringResource(R.string.act_rerun_failed)) }
                        }
                        Text(stringResource(R.string.act_delete_h), style = MaterialTheme.typography.bodySmall)
                        OutlinedButton({ confirmRun = r }, enabled = !busy) { Text(stringResource(R.string.act_delete)) }
                    }
                    HorizontalDivider()
                }
            }

            Text(stringResource(R.string.act_refresh_h), style = MaterialTheme.typography.bodySmall)
            OutlinedButton({ tick++ }, enabled = !busy) { Text(stringResource(R.string.act_refresh)) }
        }
    }

    confirmRun?.let { r ->
        ConfirmDialog(stringResource(R.string.act_confirm_del_t), stringResource(R.string.act_confirm_del_d, r.number),
            onConfirm = {
                confirmRun = null
                act(ctx.getString(R.string.act_done)) { api.deleteRun(remote!!.first, remote.second, r.id) }
            }, onDismiss = { confirmRun = null })
    }
    confirmOld?.let { list ->
        ConfirmDialog(stringResource(R.string.act_confirm_old_t), stringResource(R.string.act_confirm_old_d, list.size, days),
            onConfirm = {
                confirmOld = null
                scope.launch {
                    busy = true
                    var ok = 0; var bad = 0
                    for (r in list) {
                        try { api.deleteRun(remote!!.first, remote.second, r.id); ok++ }
                        catch (e: GitHubException) { bad++; if (e.code == 403 || e.code == 429) break } // حد الطلبات: نتوقف ونُبلغ
                        catch (_: Exception) { bad++ }
                        delay(250)
                    }
                    msg = ctx.getString(R.string.act_del_result, ok, bad)
                    busy = false; tick++
                }
            }, onDismiss = { confirmOld = null })
    }
}

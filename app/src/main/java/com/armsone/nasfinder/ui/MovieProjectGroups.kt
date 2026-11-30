package com.armsone.nasfinder.ui

import android.util.AtomicFile
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.armsone.nasfinder.data.PrivacyMode
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.util.UUID

internal data class MovieProjectGroup(val id: String, val name: String, val projects: Set<String>)

/** One index per privacy mode. Groups refer to stable draft IDs and own no project or media files. */
internal class MovieProjectGroups(root: File, private val privateMode: Boolean) {
    private val index = AtomicFile(File(root, if (privateMode) "private_movie_project_groups.json" else "movie_project_groups.json"))
    private val lock = processLock

    fun list(): List<MovieProjectGroup> = synchronized(lock) {
        check(PrivacyMode.isActive == privateMode) { "작품 모음의 공개 범위가 바뀌었습니다." }
        val text = try { index.openRead().bufferedReader(Charsets.UTF_8).use { it.readText() } }
                   catch (_: FileNotFoundException) {
                       if (index.baseFile.exists()) error("작품 모음을 읽을 수 없습니다.")
                       return@synchronized emptyList()
                   }
        val entries = JSONArray(text)
        List(entries.length()) { i ->
            val item = entries.getJSONObject(i)
            val ids = item.getJSONArray("projects")
            MovieProjectGroup(item.getString("id"), item.getString("name"), (0 until ids.length()).map(ids::getString).toSet())
        }
    }
    private fun visibleProject(id: String) = TrailerDraftStore.getAllDrafts().any { it.id == id && (privateMode || !it.isPrivate) }
    private fun write(groups: List<MovieProjectGroup>) {
        check(PrivacyMode.isActive == privateMode) { "작품 모음의 공개 범위가 바뀌었습니다." }
        val json = JSONArray().apply { groups.forEach { group ->
            put(JSONObject().put("id", group.id).put("name", group.name).put("projects", JSONArray(group.projects.toList())))
        } }
        val out = index.startWrite()
        try { out.write(json.toString().toByteArray(Charsets.UTF_8)); index.finishWrite(out) }
        catch (failure: Exception) { index.failWrite(out); throw failure }
    }
    fun create(name: String, projectId: String? = null): String = synchronized(lock) {
        val groups = list()
        val title = name.trim()
        require(title.isNotEmpty() && title.length <= 80) { "모음 이름을 1~80자로 입력하세요." }
        require(groups.none { it.name.equals(title, ignoreCase = true) }) { "같은 이름의 모음이 있습니다." }
        if (projectId != null) check(visibleProject(projectId)) { "작품을 다시 선택해 주세요." }
        val group = MovieProjectGroup(UUID.randomUUID().toString(), title, setOfNotNull(projectId))
        write(groups + group)
        group.id
    }
    fun setMembership(id: String, projectId: String, included: Boolean) = synchronized(lock) {
        val groups = list()
        check(groups.any { it.id == id }) { "작품 모음을 다시 선택해 주세요." }
        check(visibleProject(projectId)) { "작품을 다시 선택해 주세요." }
        write(groups.map { group -> if (group.id != id) group else group.copy(projects = if (included) group.projects + projectId else group.projects - projectId) })
    }
    fun dissolve(id: String) = synchronized(lock) { write(list().filterNot { it.id == id }) }
    private companion object { val processLock = Any() }
}

@Composable
internal fun MovieProjectGroupsHost(
    drafts: List<TrailerDraft>,
    content: @Composable (List<TrailerDraft>, (TrailerDraft) -> Unit, @Composable () -> Unit, Boolean) -> Unit,
) {
    val privateMode = PrivacyMode.isActive
    val context = LocalContext.current
    val store = remember(privateMode) { MovieProjectGroups(context.filesDir, privateMode) }
    var version by remember { mutableIntStateOf(0) }
    val read = remember(store, version) { runCatching(store::list) }
    val groups = read.getOrDefault(emptyList())
    var selectedId by rememberSaveable(privateMode) { mutableStateOf<String?>(null) }
    val selected = groups.find { it.id == selectedId }
    var choosing by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var dissolving by remember { mutableStateOf(false) }
    var draftId by remember { mutableStateOf<String?>(null) }
    val draft = drafts.find { it.id == draftId }
    var name by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    fun update(block: () -> Unit) {
        try { block(); version++ }
        catch (failure: Exception) { error = failure.localizedMessage ?: "작품 모음을 저장하지 못했습니다." }
    }
    content(if (selected == null) drafts else drafts.filter { it.id in selected.projects }, { draftId = it.id }, {
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    OutlinedButton(onClick = { choosing = true }, enabled = read.isSuccess) {
                        Icon(Icons.Default.Folder, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                        Text(selected?.name ?: "모든 작품"); Icon(Icons.Default.ArrowDropDown, null)
                    }
                    DropdownMenu(choosing, onDismissRequest = { choosing = false }) {
                        DropdownMenuItem(text = { Text("모든 작품") }, onClick = { selectedId = null; choosing = false })
                        groups.forEach { group ->
                            DropdownMenuItem(text = { Text(group.name) }, onClick = { selectedId = group.id; choosing = false })
                        }
                    }
                }
                if (selected != null) TextButton(onClick = { dissolving = true }) { Text("모음 해제") }
                TextButton(onClick = { name = ""; creating = true }, enabled = read.isSuccess) { Text("새 모음") }
            }
            if (read.isFailure) Text("작품 모음을 읽지 못했습니다. 기존 편집본은 아래에서 열 수 있습니다.", color = MaterialTheme.colorScheme.error)
        }
    }, selected != null)
    if (draft != null && !creating) AlertDialog(onDismissRequest = { draftId = null }, title = { Text("작품 모음에 담기") },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(draft.displayTitle, style = MaterialTheme.typography.bodyMedium)
            groups.forEach { group ->
                val checked = draft.id in group.projects
                Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox) { included ->
                    update { store.setMembership(group.id, draft.id, included) }
                }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked, null); Spacer(Modifier.width(8.dp)); Text(group.name)
                }
            }
            TextButton(onClick = { name = ""; creating = true }) { Text("새 모음 만들기") }
        } }, confirmButton = { TextButton(onClick = { draftId = null }) { Text("닫기") } })
    if (creating) AlertDialog(onDismissRequest = { creating = false }, title = { Text("새 작품 모음") },
        text = { OutlinedTextField(name, { name = it }, label = { Text("모음 이름") }, singleLine = true) },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { update {
            val id = store.create(name, draft?.id)
            if (draft == null) selectedId = id
            creating = false
        } }) { Text("만들기") } }, dismissButton = { TextButton(onClick = { creating = false }) { Text("취소") } })
    if (dissolving && selected != null) AlertDialog(onDismissRequest = { dissolving = false }, title = { Text("‘${selected.name}’ 모음을 해제할까요?") },
        text = { Text("담아 둔 작품은 ‘모든 작품’에서 계속 열 수 있습니다.") },
        confirmButton = { TextButton(onClick = { update { store.dissolve(selected.id); selectedId = null; dissolving = false } }) { Text("모음 해제") } },
        dismissButton = { TextButton(onClick = { dissolving = false }) { Text("취소") } })
    error?.let { message -> AlertDialog(onDismissRequest = { error = null }, text = { Text(message) },
        confirmButton = { TextButton(onClick = { error = null }) { Text("닫기") } }) }
}

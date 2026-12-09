package com.zeronmodz.githubtools.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.zeronmodz.githubtools.CloneState
import com.zeronmodz.githubtools.GitHubViewModel
import com.zeronmodz.githubtools.data.GhRepo

/**
 * Repository search (v1.7 redesign of the GitHub tab).
 *
 * Two separate sections, like Hasan asked — "My Repos" searches
 * only his own repositories (instant, offline filter of the
 * already-loaded list), and "GitHub" searches ALL public
 * repositories, the way GitHub's own search does.
 *
 * The query lives in the ViewModel (v1.6 fix): it used to be
 * local screen state, so going to a repo and back emptied the
 * box while the old results stayed on screen.
 *
 * Result cards show the owner's avatar + login, so it is obvious
 * whose repository each result is.
 *
 * v1.7 layout fix: the results list used to be a LazyColumn with
 * fillMaxSize() inside a Column. A fillMaxSize child in a Column
 * measures itself to the FULL screen height instead of the
 * remaining space, so the header spread out with huge gaps and
 * only 1–2 results fit on screen. The results list now uses
 * weight(1f) — the correct way to take the remaining space —
 * so the header stays compact at the top and the list fills
 * the rest of the screen.
 *
 * v1.7 filter fix: the language filter used to be a free-text
 * field (type the language, hope the spelling matches). It is
 * now a three-dot menu like GitHub's own search filters: tap
 * the three dots, choose a language and a sort from the list.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    viewModel: GitHubViewModel,
    onOpenRepo: () -> Unit,
    onBack: () -> Unit
) {
    val results by viewModel.searchResults.collectAsState()
    val searching by viewModel.searching.collectAsState()
    val error by viewModel.searchError.collectAsState()
    val query by viewModel.searchQuery.collectAsState()
    val searchTab by viewModel.searchTab.collectAsState()
    val sort by viewModel.searchSort.collectAsState()
    val language by viewModel.searchLanguage.collectAsState()
    val myRepos by viewModel.repos.collectAsState()
    val codeResults by viewModel.codeResults.collectAsState()
    val codeSearching by viewModel.codeSearching.collectAsState()
    val codeError by viewModel.codeError.collectAsState()
    val userResults by viewModel.userResults.collectAsState()
    val usersSearching by viewModel.usersSearching.collectAsState()
    val usersError by viewModel.usersError.collectAsState()
    val cloneState by viewModel.cloneState.collectAsState()
    val context = LocalContext.current

    // Clone dialog state (v1.12): which repo to clone, and the
    // name/visibility for the fresh copy in the user's account.
    var repoToClone by remember { mutableStateOf<GhRepo?>(null) }
    var cloneName by remember { mutableStateOf("") }
    var clonePrivate by remember { mutableStateOf(false) }

    // When a clone finishes, open the new repo.
    LaunchedEffect(cloneState) {
        val s = cloneState
        if (s is CloneState.Done) {
            val done = s.repo
            repoToClone = null
            viewModel.clearCloneState()
            viewModel.openRepo(done)
            onOpenRepo()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Search") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Scrollable tabs (v1.11): four tabs now (Users added),
            // and a fixed TabRow would squeeze "My Repos" until it
            // wraps — the same bug the hub tabs had in v1.6.
            ScrollableTabRow(selectedTabIndex = searchTab, edgePadding = 0.dp) {
                Tab(selected = searchTab == 0, onClick = { viewModel.setSearchTab(0) }, text = { Text("My Repos") })
                Tab(selected = searchTab == 1, onClick = { viewModel.setSearchTab(1) }, text = { Text("GitHub") })
                Tab(selected = searchTab == 2, onClick = { viewModel.setSearchTab(2); viewModel.searchCode(query) }, text = { Text("Code") })
                Tab(selected = searchTab == 3, onClick = { viewModel.setSearchTab(3); viewModel.searchUsers(query) }, text = { Text("Users") })
            }
            OutlinedTextField(
                value = query,
                onValueChange = { viewModel.setSearchQuery(it) },
                label = { Text(if (searchTab == 0) "Search my repositories" else if (searchTab == 1) "Search repositories" else if (searchTab == 2) "Search code" else "Search users") },
                placeholder = { Text(if (searchTab == 0) "e.g. github-tools" else if (searchTab == 1) "e.g. android, kotlin, sora-editor" else if (searchTab == 2) "e.g. fun main, class MainActivity" else "e.g. torvalds, gaearon") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        if (searchTab == 1) viewModel.searchRepos(query)
                        else if (searchTab == 2) viewModel.searchCode(query)
                        else if (searchTab == 3) viewModel.searchUsers(query)
                    }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )
            if (searchTab == 0) {
                // -------- My Repos: instant filter of the loaded list --------
                val filtered = remember(query, myRepos) {
                    if (query.isBlank()) myRepos
                    else myRepos.filter {
                        it.name.contains(query, ignoreCase = true) ||
                            it.fullName.contains(query, ignoreCase = true) ||
                            (it.description?.contains(query, ignoreCase = true) == true)
                    }
                }
                if (filtered.isEmpty()) {
                    Box(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (query.isBlank()) "Your repositories — type to filter them."
                            else "No matching repositories.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                } else {
                    LazyColumn(modifier = Modifier.weight(1f)) {
                        items(filtered, key = { it.id }) { repo ->
                            SearchRepoRow(repo, onClone = {
                                repoToClone = it
                                cloneName = it.name
                                clonePrivate = it.private
                            }) {
                                viewModel.openRepo(repo)
                                onOpenRepo()
                            }
                        }
                    }
                }
            } else if (searchTab == 1) {
                // -------- GitHub: global search with a three-dot filter menu --------
                SearchFilterRow(
                    sort = sort,
                    language = language,
                    onSortChange = { viewModel.setSearchSort(it) },
                    onLanguageChange = { viewModel.setSearchLanguage(it) }
                )
                when {
                    searching -> {
                        Box(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) { CircularProgressIndicator() }
                    }
                    error != null -> {
                        Box(modifier = Modifier.weight(1f).padding(16.dp)) { ErrorText(error!!) }
                    }
                    results.isEmpty() -> {
                        Box(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                if (query.isBlank()) "Search all of GitHub — type a name and press Search."
                                else "No repositories found.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                    else -> {
                        LazyColumn(modifier = Modifier.weight(1f)) {
                            items(results, key = { it.id }) { repo ->
                                SearchRepoRow(repo, onClone = {
                                    repoToClone = it
                                    cloneName = it.name
                                    clonePrivate = it.private
                                }) {
                                    viewModel.openRepo(repo)
                                    onOpenRepo()
                                }
                            }
                        }
                    }
                }
            } else if (searchTab == 2) {
                // -------- Code: search code across GitHub (v1.8) --------
                when {
                    codeSearching -> {
                        Box(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) { CircularProgressIndicator() }
                    }
                    codeError != null -> {
                        Box(modifier = Modifier.weight(1f).padding(16.dp)) { ErrorText(codeError!!) }
                    }
                    codeResults.isEmpty() -> {
                        Box(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                if (query.isBlank()) "Search code on GitHub — type a word and press Search."
                                else "No code found.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                    else -> {
                        LazyColumn(modifier = Modifier.weight(1f)) {
                            items(codeResults, key = { it.htmlUrl }) { result ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            context.startActivity(
                                                Intent(Intent.ACTION_VIEW, Uri.parse(result.htmlUrl))
                                            )
                                        }
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (!result.repoOwnerAvatarUrl.isNullOrBlank()) {
                                        AsyncImage(
                                            model = result.repoOwnerAvatarUrl,
                                            contentDescription = result.repoFullName,
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(CircleShape)
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            result.name,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        Text(
                                            result.path,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            result.repoFullName,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // -------- Users: search people on GitHub (v1.11) --------
                when {
                    usersSearching -> {
                        Box(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) { CircularProgressIndicator() }
                    }
                    usersError != null -> {
                        Box(modifier = Modifier.weight(1f).padding(16.dp)) { ErrorText(usersError!!) }
                    }
                    userResults.isEmpty() -> {
                        Box(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                if (query.isBlank()) "Search people on GitHub — type a username and press Search."
                                else "No users found.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                    else -> {
                        LazyColumn(modifier = Modifier.weight(1f)) {
                            items(userResults, key = { it.login }) { user ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            context.startActivity(
                                                Intent(
                                                    Intent.ACTION_VIEW,
                                                    Uri.parse("https://github.com/${user.login}")
                                                )
                                            )
                                        }
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (!user.avatarUrl.isNullOrBlank()) {
                                        AsyncImage(
                                            model = user.avatarUrl,
                                            contentDescription = user.login,
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(CircleShape)
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            user.login,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        if (!user.name.isNullOrBlank()) {
                                            Text(
                                                user.name,
                                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Clone dialog (v1.12): a fresh copy in the user's account —
    // NOT a fork. The new repo gets the source's latest files in
    // one new commit by the user: no fork link, no stars, no
    // issues, no comments, no old history.
    val toClone = repoToClone
    if (toClone != null) {
        AlertDialog(
            onDismissRequest = {
                if (cloneState !is CloneState.Running) repoToClone = null
            },
            title = { Text("Clone ${toClone.fullName}", maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column {
                    Text(
                        "A fresh copy in your account — NOT a fork. The new repository gets the latest files in one new commit by you: no fork link, no stars, no issues, no comments, no old history.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = cloneName,
                        onValueChange = { cloneName = it },
                        label = { Text("New repository name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = cloneState !is CloneState.Running
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !clonePrivate,
                            onClick = { clonePrivate = false },
                            label = { Text("Public") },
                            enabled = cloneState !is CloneState.Running
                        )
                        FilterChip(
                            selected = clonePrivate,
                            onClick = { clonePrivate = true },
                            label = { Text("Private") },
                            enabled = cloneState !is CloneState.Running
                        )
                    }
                    when (val s = cloneState) {
                        is CloneState.Running -> {
                            Spacer(modifier = Modifier.height(12.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(s.message, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        is CloneState.Error -> {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(s.message, color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall)
                        }
                        else -> Unit
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.cloneRepo(toClone, cloneName, clonePrivate) },
                    enabled = cloneState !is CloneState.Running && cloneName.isNotBlank()
                ) { Text("Clone") }
            },
            dismissButton = {
                TextButton(
                    onClick = { repoToClone = null },
                    enabled = cloneState !is CloneState.Running
                ) { Text("Cancel") }
            }
        )
    }
}

/** The languages GitHub's search knows, offered as a chooser. */
private val SEARCH_LANGUAGES = listOf(
    "Kotlin", "Java", "Python", "JavaScript", "TypeScript", "Go", "Rust",
    "C", "C++", "C#", "Swift", "Dart", "HTML", "CSS", "Shell", "Ruby",
    "PHP", "Scala", "R", "Lua", "Haskell", "Elixir", "Zig", "Vue",
    "Objective-C", "Jupyter Notebook", "TeX"
).distinct()

/** Sort options for GitHub search: value GitHub expects, label shown. */
private val SORT_OPTIONS = listOf(
    null to "Best match",
    "stars" to "Most stars",
    "forks" to "Most forks",
    "updated" to "Recently updated"
)

/**
 * One compact filter row for the GitHub tab: a three-dot button
 * that opens a menu (like GitHub's own search filters) with a
 * Sort section and a Language section, plus a summary of the
 * current choice. Replaces the old free-text language field
 * and the four FilterChips (the 4th chip did not fit on screen
 * and was cut off).
 */
@Composable
private fun SearchFilterRow(
    sort: String?,
    language: String,
    onSortChange: (String?) -> Unit,
    onLanguageChange: (String) -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    val sortLabel = SORT_OPTIONS.firstOrNull { it.first == sort }?.second ?: "Best match"
    val languageLabel = language.ifBlank { "Any language" }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OutlinedButton(onClick = { menuOpen = true }) {
            Icon(Icons.Filled.MoreVert, contentDescription = "Filter")
            Spacer(modifier = Modifier.width(4.dp))
            Text("Filter")
        }
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            "$sortLabel · $languageLabel",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        DropdownMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false }
        ) {
            Text(
                "Sort",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
            SORT_OPTIONS.forEach { (value, label) ->
                DropdownMenuItem(
                    text = { Text(label) },
                    onClick = {
                        onSortChange(value)
                        menuOpen = false
                    },
                    leadingIcon = {
                        if (sort == value) Icon(Icons.Filled.Check, contentDescription = null)
                    }
                )
            }
            HorizontalDivider()
            Text(
                "Language",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
            DropdownMenuItem(
                text = { Text("Any language") },
                onClick = {
                    onLanguageChange("")
                    menuOpen = false
                },
                leadingIcon = {
                    if (language.isBlank()) Icon(Icons.Filled.Check, contentDescription = null)
                }
            )
            SEARCH_LANGUAGES.forEach { lang ->
                DropdownMenuItem(
                    text = { Text(lang) },
                    onClick = {
                        onLanguageChange(lang)
                        menuOpen = false
                    },
                    leadingIcon = {
                        if (language == lang) Icon(Icons.Filled.Check, contentDescription = null)
                    }
                )
            }
        }
    }
}

@Composable
private fun SearchRepoRow(repo: GhRepo, onClone: (GhRepo) -> Unit = {}, onClick: () -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!repo.ownerAvatarUrl.isNullOrBlank()) {
            AsyncImage(
                model = repo.ownerAvatarUrl,
                contentDescription = repo.ownerLogin,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
            )
            Spacer(modifier = Modifier.width(12.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                repo.fullName,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium
            )
            if (!repo.description.isNullOrBlank()) {
                Text(
                    repo.description, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                listOfNotNull(
                    if (repo.private) "Private" else "Public",
                    repo.language,
                    "★ ${repo.stars}",
                    "⑂ ${repo.forks}",
                    "Updated ${repo.updatedAt.take(10)}"
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        // Clone menu (v1.12): a fresh copy in the user's account,
        // NOT a fork — see the clone dialog below.
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(Icons.Filled.MoreVert, contentDescription = "More actions")
            }
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false }
            ) {
                DropdownMenuItem(
                    text = { Text("Clone") },
                    onClick = {
                        menuOpen = false
                        onClone(repo)
                    }
                )
            }
        }
    }
}

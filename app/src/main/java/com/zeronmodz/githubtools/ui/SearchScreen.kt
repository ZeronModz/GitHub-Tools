package com.zeronmodz.githubtools.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.zeronmodz.githubtools.GitHubViewModel
import com.zeronmodz.githubtools.data.GhRepo

/**
 * Repository search (v1.6 redesign): two separate sections, like
 * Hasan asked — "My Repos" searches only his own repositories
 * (instant, offline filter of the already-loaded list), and
 * "GitHub" searches ALL public repositories with sort + language
 * filters, the way GitHub's own search does.
 *
 * The query lives in the ViewModel now (v1.6 fix): it used to be
 * local screen state, so going to a repo and back emptied the box
 * while the old results stayed on screen.
 *
 * Result cards show the owner's avatar + login, so it is obvious
 * whose repository each result is.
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
            TabRow(selectedTabIndex = searchTab) {
                Tab(selected = searchTab == 0, onClick = { viewModel.setSearchTab(0) }, text = { Text("My Repos") })
                Tab(selected = searchTab == 1, onClick = { viewModel.setSearchTab(1) }, text = { Text("GitHub") })
            }
            OutlinedTextField(
                value = query,
                onValueChange = { viewModel.setSearchQuery(it) },
                label = { Text(if (searchTab == 0) "Search my repositories" else "Search repositories") },
                placeholder = { Text(if (searchTab == 0) "e.g. github-tools" else "e.g. android, kotlin, sora-editor") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = { if (searchTab == 1) viewModel.searchRepos(query) }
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
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            if (query.isBlank()) "Your repositories — type to filter them."
                            else "No matching repositories.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                } else {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(filtered, key = { it.id }) { repo ->
                            SearchRepoRow(repo) {
                                viewModel.openRepo(repo)
                                onOpenRepo()
                            }
                        }
                    }
                }
            } else {
                // -------- GitHub: global search with sort + language --------
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val sortOptions = listOf(
                        null to "Best match",
                        "stars" to "Most stars",
                        "forks" to "Most forks",
                        "updated" to "Recently updated"
                    )
                    sortOptions.forEach { (value, label) ->
                        FilterChip(
                            selected = sort == value,
                            onClick = { viewModel.setSearchSort(value) },
                            label = { Text(label) },
                            modifier = Modifier.padding(end = 6.dp)
                        )
                    }
                }
                OutlinedTextField(
                    value = language,
                    onValueChange = { viewModel.setSearchLanguage(it) },
                    label = { Text("Language filter (optional)") },
                    placeholder = { Text("e.g. Kotlin") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = { viewModel.searchRepos(query) }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                )
                Spacer(modifier = Modifier.height(4.dp))
                when {
                    searching -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    error != null -> {
                        Box(modifier = Modifier.padding(16.dp)) { ErrorText(error!!) }
                    }
                    results.isEmpty() -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                if (query.isBlank()) "Search all of GitHub — type a name and press Search."
                                else "No repositories found.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                    else -> {
                        LazyColumn(modifier = Modifier.fillMaxSize()) {
                            items(results, key = { it.id }) { repo ->
                                SearchRepoRow(repo) {
                                    viewModel.openRepo(repo)
                                    onOpenRepo()
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchRepoRow(repo: GhRepo, onClick: () -> Unit) {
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
    }
}

package dev.pschmitt.alles.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import dev.pschmitt.alles.net.AllesApi
import dev.pschmitt.alles.net.ApiException
import dev.pschmitt.alles.net.Profile
import dev.pschmitt.alles.net.ProfileTabs
import dev.pschmitt.alles.net.ProfileUpdate
import dev.pschmitt.alles.net.TAB_LABELS
import dev.pschmitt.alles.ui.theme.Alles
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

// The same cards as the web app (web/app.js `tabsPanel` and `accessPanel`).

private val accessLevels = listOf("off" to "Off", "read" to "Read only", "write" to "Read & write")

/** Save the profile's tabs section; on a conflict, load the newer profile. */
private suspend fun saveTabs(
    api: AllesApi,
    profile: Profile,
    tabs: ProfileTabs,
    onProfile: (Profile) -> Unit,
    onMessage: (String) -> Unit,
    done: String? = null,
) {
    try {
        onProfile(api.saveProfile(profile.username, ProfileUpdate(profile.version, tabs = tabs)))
        done?.let(onMessage)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (e is ApiException && e.code == 409) {
            runCatching { api.profile(profile.username) }.getOrNull()?.let(onProfile)
        }
        onMessage((e as? ApiException)?.readable ?: e.message ?: "Couldn't save")
    }
}

/** Settings: the user shows or hides the tabs they have. */
@Composable
fun TabsCard(
    profile: Profile,
    api: AllesApi,
    onProfile: (Profile) -> Unit,
    onMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Alles.Surface)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Tabs", style = MaterialTheme.typography.titleLarge, color = Alles.Text)
        Text(
            "Hide tabs you don't use. They still open from links and the palette.",
            color = Alles.Muted,
            style = MaterialTheme.typography.bodyMedium,
        )
        val shown =
            profile.availableTabs.filter { it != "home" && profile.tabs.access[it] != "off" }
        if (shown.isEmpty()) {
            Text(
                "Nothing to choose: you only have Today.",
                color = Alles.Muted,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        for (id in shown) {
            val readOnly = profile.tabs.access[id] == "read"
            SwitchRow(
                title = "Show ${TAB_LABELS[id] ?: id}",
                subtitle =
                    if (readOnly) "Read only, set by an admin." else "In the bar at the bottom.",
                checked = id !in profile.tabs.hidden,
                enabled = true,
                onChange = { visible ->
                    val hidden =
                        if (visible) profile.tabs.hidden - id
                        else (profile.tabs.hidden + id).distinct()
                    scope.launch {
                        saveTabs(
                            api,
                            profile,
                            ProfileTabs(profile.tabs.access, hidden),
                            onProfile,
                            onMessage,
                        )
                    }
                },
            )
        }
    }
}

/** Manage: an admin sets each tab to off, read only or read and write. */
@Composable
fun AccessCard(
    profile: Profile,
    name: String,
    self: Boolean,
    api: AllesApi,
    onProfile: (Profile) -> Unit,
    onMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Alles.Surface)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Access", style = MaterialTheme.typography.titleLarge, color = Alles.Text)
        Text(
            "What ${if (self) "you" else name} may use. Read only shows everything but changes " +
                "nothing; Off hides the tab.",
            color = Alles.Muted,
            style = MaterialTheme.typography.bodyMedium,
        )
        if (profile.availableTabs.isEmpty()) {
            Text(
                "${if (self) "You have" else "$name has"} no services set up besides Today.",
                color = Alles.Muted,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        for (id in profile.availableTabs) {
            val level = profile.tabs.access[id] ?: "write"
            val label = TAB_LABELS[id] ?: id
            Text(
                if (id != "home" && id in profile.tabs.hidden) "$label · hidden by them" else label,
                style = MaterialTheme.typography.titleMedium,
                color = Alles.TextSoft,
                modifier = Modifier.padding(top = 6.dp),
            )
            Segmented(
                options = accessLevels,
                selected = accessLevels.first { it.first == level },
                label = { it.second },
                onSelect = { choice ->
                    if (choice.first != level) {
                        val access = profile.tabs.access.toMutableMap()
                        // Read and write is the default: no entry.
                        if (choice.first == "write") access.remove(id)
                        else access[id] = choice.first
                        scope.launch {
                            saveTabs(
                                api,
                                profile,
                                ProfileTabs(access, profile.tabs.hidden),
                                onProfile,
                                onMessage,
                                done = "$label: ${choice.second.lowercase()}",
                            )
                        }
                    }
                },
            )
        }
    }
}

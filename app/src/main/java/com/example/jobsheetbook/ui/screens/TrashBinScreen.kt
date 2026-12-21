package com.example.jobsheetbook.ui.screens

import androidx.lifecycle.compose.collectAsStateWithLifecycle

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.res.stringResource
import com.example.jobsheetbook.R
import com.example.jobsheetbook.util.PhoneNormalizer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.example.jobsheetbook.domain.models.Job
import com.example.jobsheetbook.ui.viewmodel.JobViewModel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashBinScreen(
    onBack: () -> Unit,
    viewModel: JobViewModel = hiltViewModel()
) {
    var query by remember { mutableStateOf("") }
    var jobToDeletePermanently by remember { mutableStateOf<Job?>(null) }
    val deletedJobsFlow = remember(query) { viewModel.getDeletedJobs(query) }
    val deletedJobs by deletedJobsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    if (jobToDeletePermanently != null) {
        val targetJob = jobToDeletePermanently!!
        AlertDialog(
            onDismissRequest = { jobToDeletePermanently = null },
            shape = RoundedCornerShape(20.dp),
            title = {
                Text(
                    stringResource(R.string.dialog_title_permanent_delete),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    stringResource(R.string.dialog_msg_permanent_delete, targetJob.displayId)
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val toDelete = targetJob
                        jobToDeletePermanently = null
                        viewModel.permanentlyDeleteJob(toDelete.jobId) { deleted ->
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    if (deleted) "${toDelete.displayId} permanently deleted"
                                    else "This job could not be deleted"
                                )
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(stringResource(R.string.action_delete_permanently), fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { jobToDeletePermanently = null },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Trash Bin") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                windowInsets = WindowInsets(0),
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                    navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
                    actionIconContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                stringResource(R.string.trash_bin_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Search deleted jobs") },
                placeholder = { Text("Job number, customer, phone, device, or issue") }
            )

            if (deletedJobs.isEmpty()) {
                Text(
                    if (query.isBlank()) "Trash Bin is empty" else "No deleted jobs match your search",
                    modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                val restoringIds = remember { androidx.compose.runtime.mutableStateMapOf<Long, Boolean>() }
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(deletedJobs, key = { it.jobId }) { job ->
                        DeletedJobCard(
                            job = job,
                            onRestore = {
                                if (restoringIds[job.jobId] == true) return@DeletedJobCard
                                restoringIds[job.jobId] = true
                                viewModel.restoreDeletedJob(job.jobId) { restored ->
                                    restoringIds.remove(job.jobId)
                                    scope.launch {
                                        snackbarHostState.showSnackbar(
                                            if (restored) "${job.displayId} restored" else "This job could not be restored"
                                        )
                                    }
                                }
                            },
                            onDeletePermanently = {
                                jobToDeletePermanently = job
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DeletedJobCard(
    job: Job,
    onRestore: () -> Unit,
    onDeletePermanently: () -> Unit
) {
    val date = remember(job.createdAt) {
        SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(job.createdAt))
    }
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(job.displayId, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Text(date, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(job.customerName.ifBlank { "No customer name" }, style = MaterialTheme.typography.bodyMedium)
            Text(
                listOf(job.make, job.model).filter { it.isNotBlank() }.joinToString(" ").ifBlank { job.itemType },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (job.customerPhone.isNotBlank()) {
                Text(PhoneNormalizer.formatForDisplay(job.customerPhone), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.size(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onDeletePermanently,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = com.example.jobsheetbook.ui.theme.RubyRed
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = null,
                        tint = com.example.jobsheetbook.ui.theme.RubyRed,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.size(6.dp))
                    Text(stringResource(R.string.action_delete_permanently))
                }
                Button(
                    onClick = onRestore,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(stringResource(R.string.action_restore_job))
                }
            }
        }
    }
}

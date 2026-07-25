package com.translatehub.demo

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    modifier: Modifier = Modifier,
    viewModel: ContentViewModel = viewModel()
) {
    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("TranslateHub Demo") },
            actions = {
                IconButton(onClick = { viewModel.showLanguagePicker() }) {
                    Icon(Icons.Default.Language, contentDescription = "Select Language")
                }
            }
        )

        Column(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Default.Language,
                contentDescription = null,
                modifier = Modifier.size(64.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = viewModel.greeting,
                style = MaterialTheme.typography.headlineSmall
            )
        }
    }

    if (viewModel.isLanguagePickerPresented) {
        LanguagePickerSheet(
            viewModel = viewModel,
            onDismiss = { viewModel.hideLanguagePicker() }
        )
    }
}

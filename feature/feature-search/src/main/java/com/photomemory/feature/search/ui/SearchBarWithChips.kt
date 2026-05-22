package com.photomemory.feature.search.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.photomemory.core.model.ParsedQuery
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SearchBarWithChips(
    query: String,
    parsed: ParsedQuery?,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("e.g. Rahul at the beach last summer") },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = onClear) {
                        Icon(Icons.Outlined.Clear, contentDescription = "Clear")
                    }
                }
            },
            singleLine = true,
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                imeAction = ImeAction.Search,
            ),
        )

        if (parsed != null) {
            val chips = mutableListOf<ChipData>()
            parsed.personLabels.forEach { chips += ChipData("Person: $it", MaterialTheme.colorScheme.primary) }
            parsed.dateRange?.let {
                val fmt = SimpleDateFormat("MMM yyyy", Locale.getDefault())
                chips += ChipData("Date: ${fmt.format(Date(it.start))} – ${fmt.format(Date(it.end))}", MaterialTheme.colorScheme.tertiary)
            }
            parsed.colorTerms.forEach { chips += ChipData("Color: $it") }
            parsed.locationTerms.forEach { chips += ChipData("Location: $it") }
            parsed.textTerms.forEach { chips += ChipData("Text: $it", MaterialTheme.colorScheme.secondary) }
            if (parsed.isScreenshotQuery) chips += ChipData("Screenshots")
            if (parsed.recencyBoost) chips += ChipData("Recent")

            if (chips.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    chips.forEach { chip ->
                        AssistChip(
                            onClick = {},
                            label = { Text(chip.label) },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            ),
                        )
                    }
                }
            }
        }
    }
}

private data class ChipData(
    val label: String,
    val tint: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified,
)

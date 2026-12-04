package pl.edu.agh.student.mobiletuner.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.edu.agh.student.mobiletuner.Note
import pl.edu.agh.student.mobiletuner.Preset
import pl.edu.agh.student.mobiletuner.ui.theme.MobileTunerTheme

/** One button per string of the active preset. Tapping sets the target. */
@Composable
fun StringButtons(
    notes: List<Int>,
    selected: Int,
    tuned: Set<Int>,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        notes.forEachIndexed { index, midi ->
            NoteChip(
                label = Note.name(midi),
                isSelected = index == selected,
                isTuned = index in tuned,
                onClick = { onSelect(index) },
                modifier = Modifier
                    .weight(1f)
                    .semantics {
                        contentDescription = "String ${notes.size - index}, ${Note.fullName(midi)}"
                    },
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun StringButtonsPreview() {
    MobileTunerTheme {
        StringButtons(
            notes = Preset.halfStepDown.tuning.notes,
            selected = 0,
            tuned = setOf(0, 2),
            onSelect = {},
            modifier = Modifier.padding(16.dp),
        )
    }
}

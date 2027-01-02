package com.lex90s.videodownloader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp

/**
 * Downloading only part of a video: from [start] to [end], in seconds.
 * [end] is null for "until the video ends".
 */
data class Trim(val start: Int, val end: Int?) {

    /** How yt-dlp wants to be told which part to download, like "*30-75". */
    val engineOption: String get() = "*$start-${end ?: "inf"}"

    /** False if the end isn't after the start, so there's nothing to download. */
    val makesSense: Boolean get() = end == null || end > start

    companion object {
        /**
         * Reads the two times typed on the screen. An empty start means the
         * beginning, and an empty end means the end of the video. Returns null
         * if both are empty, which is simply the whole video.
         */
        fun fromTyped(start: String, end: String): Trim? {
            val from = seconds(start) ?: 0
            val to = seconds(end)
            return if (from == 0 && to == null) null else Trim(from, to)
        }

        /** Turns typed digits into seconds: "115" is 1:15, so 75. Null if nothing was typed. */
        private fun seconds(digits: String): Int? {
            if (digits.isEmpty()) return null
            val padded = digits.padStart(6, '0')
            return padded.substring(0, 2).toInt() * 3600 +
                padded.substring(2, 4).toInt() * 60 +
                padded.substring(4, 6).toInt()
        }
    }
}

/** The boxes that open when you press Trim: where the part you want starts and ends. */
@Composable
fun TrimTimes(
    start: String,
    end: String,
    trim: Trim?,
    onChange: (start: String, end: String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TimeBox("Start", start, ImeAction.Next, Modifier.weight(1f)) { onChange(it, end) }
            TimeBox("End", end, ImeAction.Done, Modifier.weight(1f)) { onChange(start, it) }
        }
        if (trim?.makesSense == false) {
            Text("The end needs to be after the start.", color = MaterialTheme.colorScheme.error)
        } else {
            Text(
                "Only this part is downloaded. Type 115 for 1:15. Leave a box empty to " +
                    "start at the beginning or stop at the end. The saved video can start " +
                    "a few seconds early.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

/**
 * A box for a time. You only type digits and the colons appear by themselves,
 * like on a kitchen timer, because number keyboards often have no colon.
 */
@Composable
private fun TimeBox(
    label: String,
    digits: String,
    action: ImeAction,
    modifier: Modifier,
    onChange: (String) -> Unit,
) {
    val shown = withColons(digits)
    OutlinedTextField(
        // Keep the cursor at the end, where the next digit goes.
        value = TextFieldValue(shown, TextRange(shown.length)),
        onValueChange = { typed ->
            val new = typed.text.filter { it in '0'..'9' }.trimStart('0')
            if (new.length <= 6) onChange(new)
        },
        label = { Text(label) },
        placeholder = { Text("0:00") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = action),
        modifier = modifier.fillMaxWidth(),
    )
}

/** Shows typed digits as a time: "5" is 0:05, "115" is 1:15 and "10230" is 1:02:30. */
private fun withColons(digits: String): String = when {
    digits.isEmpty() -> ""
    digits.length <= 4 -> digits.padStart(3, '0').let { it.dropLast(2) + ":" + it.takeLast(2) }
    else -> digits.dropLast(4) + ":" + digits.takeLast(4).take(2) + ":" + digits.takeLast(2)
}

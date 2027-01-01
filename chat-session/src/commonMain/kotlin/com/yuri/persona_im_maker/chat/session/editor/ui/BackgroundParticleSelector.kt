package com.yuri.persona_im_maker.chat.session.editor.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.yuri.im.schema.BackgroundParticle
import com.yuri.im.ui.resource.icon.MyIconPack
import com.yuri.im.ui.resource.icon.myiconpack.Check
import com.yuri.persona_im_maker.chat.session.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun BackgroundParticleSelector(
    modifier: Modifier = Modifier.wrapContentSize(),
    current: BackgroundParticle,
    select: (BackgroundParticle) -> Unit
) {
    val currentString = stringResource(getBackgroundParticleName(current))

    val options = remember { BackgroundParticle.entries.filterNot { it == BackgroundParticle.UNKNOWN } }
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = modifier,
    ) {
        TextField(
            // The `menuAnchor` modifier must be passed to the text field to handle
            // expanding/collapsing the menu on click. A read-only text field has
            // the anchor type `PrimaryNotEditable`.
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
            value = currentString,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(stringResource(ChatSessionRes.string.background_particle)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            colors = ExposedDropdownMenuDefaults.textFieldColors(),
        )

        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = MenuDefaults.groupStandardContainerColor,
            shape = MenuDefaults.standaloneGroupShape,
            modifier = Modifier
        ) {
            val optionCount = options.size
            options.forEachIndexed { index, option ->
                SelectableDropdownMenuItem(
                    shapes = MenuDefaults.itemShape(index, optionCount),
                    text = {
                        Text(
                            stringResource(getBackgroundParticleName(option)),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    },
                    selected = current == option,
                    onClick = {
                        expanded = false
                        select(option)
                    },
                    selectedLeadingIcon = { Icon(MyIconPack.Check, contentDescription = null) },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                )
            }
        }
    }
}

private fun getBackgroundParticleName(backgroundParticle: BackgroundParticle): StringResource {
    return when (backgroundParticle) {
        BackgroundParticle.NONE, BackgroundParticle.UNKNOWN -> ChatSessionRes.string.background_particle_none
        BackgroundParticle.SAKURA -> ChatSessionRes.string.background_particle_sakura
        BackgroundParticle.SNOWFLAKE -> ChatSessionRes.string.background_particle_snowflake
    }
}

@Preview
@Composable
private fun TestBackgroundParticleSelector() {
    MaterialTheme {
        Box {
            BackgroundParticleSelector(
                current = BackgroundParticle.NONE,
                select = {}
            )
        }
    }
}

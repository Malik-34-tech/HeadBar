package com.akira.island.ui.screens

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Email
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.vectorResource
import com.akira.island.R
import com.akira.island.core.tr
import com.akira.island.ui.Group
import com.akira.island.ui.GroupItem
import com.akira.island.ui.Page
import com.akira.island.ui.Pos
import com.akira.island.ui.Tile

/** Feedback and contact details for this build. */
const val FEEDBACK_EMAIL = "malikbilal3885933@gmail.com"
const val GITHUB_PROFILE_URL = "https://github.com/Malik-34-tech"

/** Entry point kept separate from the existing About implementation. */
@Composable
fun SupportAuthorItem(onClick: () -> Unit) {
    GroupItem(
        Pos.Single, Icons.Rounded.Email,
        tr("Связь с разработчиком", "Contact the developer"),
        FEEDBACK_EMAIL,
        color = Tile.Purple, onClick = onClick,
    ) { Arrow() }
    InfoText(tr(
        "Спасибо @uswer1106 за помощь в развитии Head Bar!",
        "Thank you @uswer1106 for helping improve Head Bar!",
    ))
}

@Composable
fun SupportScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val openError = tr("Не удалось открыть ссылку", "Couldn't open the link")
    fun openLink(url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, openError, Toast.LENGTH_SHORT).show()
        } catch (_: SecurityException) {
            Toast.makeText(context, openError, Toast.LENGTH_SHORT).show()
        }
    }
    fun openEmail() {
        try {
            context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$FEEDBACK_EMAIL")))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, openError, Toast.LENGTH_SHORT).show()
        } catch (_: SecurityException) {
            Toast.makeText(context, openError, Toast.LENGTH_SHORT).show()
        }
    }

    Page(tr("Связь с разработчиком", "Contact the developer"), onBack) {
        InfoText(tr(
            "Head Bar развивает Малик Билал. Нашли ошибку или есть идея — напишите на почту или зайдите на GitHub.",
            "Head Bar is made by Malik Bilal. Found a bug or have an idea — write an email or visit GitHub.",
        ))
        Group {
            GroupItem(
                Pos.First, Icons.Rounded.Email, tr("Почта", "Email"),
                FEEDBACK_EMAIL,
                color = Tile.Blue,
                onClick = { openEmail() },
            ) { Arrow() }
            GroupItem(
                Pos.Last, ImageVector.vectorResource(R.drawable.ic_github), "GitHub",
                tr("Профиль разработчика", "The developer's profile"),
                color = Tile.Purple,
                onClick = { openLink(GITHUB_PROFILE_URL) },
            ) { Arrow() }
        }
    }
}

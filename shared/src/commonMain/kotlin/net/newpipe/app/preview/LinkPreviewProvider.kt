/*
 * SPDX-FileCopyrightText: 2026 NewPipe e.V. <https://newpipe-ev.de>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package net.newpipe.app.preview

import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import net.newpipe.app.model.Link

/**
 * Preview provider for composable working with [Link]
 */
class LinkPreviewProvider : PreviewParameterProvider<Link> {

    override val values: Sequence<Link>
        get() = sequenceOf(
            Link(
                title = "NewestPipe on GitHub",
                description = "NewestPipe — a NewPipe fork with yt-dlp, an offline library and a stealth queue.",
                action = "View on GitHub",
                url = "https://github.com/Antonio-Faure/newestpipe"
            )
        )
}

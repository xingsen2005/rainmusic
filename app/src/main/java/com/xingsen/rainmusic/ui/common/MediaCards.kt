package com.xingsen.rainmusic.ui.common

import com.xingsen.rainmusic.R
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xingsen.rainmusic.data.model.Album
import com.xingsen.rainmusic.data.model.Artist
import com.xingsen.rainmusic.ui.theme.Radius
import com.xingsen.rainmusic.ui.theme.Size
import com.xingsen.rainmusic.ui.theme.Space
import com.xingsen.rainmusic.util.CoverImage
import com.xingsen.rainmusic.util.CoverKind

/** 专辑网格卡片：方形封面 + 专辑名（原型双列） */
@Composable
fun AlbumCard(
    album: Album,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.clickable(onClick = onClick)) {
        CoverImage(
            uri = album.coverUri,
            kind = CoverKind.ALBUM,
            contentDescription = null,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(Radius.coverLarge))
                .aspectRatio(1f)
        )
        Text(
            text = album.displayName,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp)
        )
    }
}

/** 艺术家列表行：圆形头像 + 名称 + "N 首歌曲" */
@Composable
fun ArtistRow(
    artist: Artist,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = Size.mediaRowHeight)
            .clickable(onClick = onClick)
            .padding(horizontal = Space.gutter, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CoverImage(
            uri = artist.coverUri,
            kind = CoverKind.ARTIST,
            contentDescription = null,
            modifier = Modifier
                .size(Size.songCover)
                .clip(RoundedCornerShape(50))
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp)
        ) {
            Text(
                text = artist.displayName,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = stringResource(R.string.count_songs, artist.songCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
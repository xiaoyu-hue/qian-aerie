package app.aerie.qian.feature.album

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import app.aerie.qian.AppContainer
import app.aerie.qian.domain.usecase.AlbumFilter
import coil.compose.AsyncImage

@Composable
fun AlbumScreen(
    container: AppContainer,
    onOpenPhoto: (String) -> Unit,
    onTakePhoto: () -> Unit,
) {
    var filter by remember { mutableStateOf(AlbumFilter.ALL) }
    val items = remember(filter) { container.album.items(filter) }
    val groups = remember(items) { container.album.monthGroups(items) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("时刻", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            FilterChip(
                selected = filter == AlbumFilter.ALL,
                onClick = { filter = AlbumFilter.ALL },
                label = { Text("全部") },
            )
            Spacer(Modifier.width(8.dp))
            FilterChip(
                selected = filter == AlbumFilter.FAVORITE,
                onClick = { filter = AlbumFilter.FAVORITE },
                label = { Text("收藏") },
            )
        }

        if (items.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize().weight(1f),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    if (filter == AlbumFilter.FAVORITE) "还没有收藏的照片" else "还没有共同照片",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(16.dp))
                Button(onClick = onTakePhoto, shape = RoundedCornerShape(999.dp)) {
                    Text("拍第一张")
                }
            }
            return@Column
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.fillMaxSize().weight(1f),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            groups.forEach { (month, monthItems) ->
                items(
                    listOf(month),
                    key = { "month-$it" },
                    span = { GridItemSpan(2) },
                ) { label ->
                    Text(
                        label,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
                    )
                }
                items(monthItems, key = { it.mediaId }) { photo ->
                    val file = container.album.file(photo.mediaId)
                    AsyncImage(
                        model = file,
                        contentDescription = "共同照片",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(150.dp)
                            .clickable { onOpenPhoto(photo.mediaId) },
                    )
                }
            }
        }
    }
}

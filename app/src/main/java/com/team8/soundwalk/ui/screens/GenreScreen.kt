package com.team8.soundwalk.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.team8.soundwalk.mock.COMMON_RULES
import com.team8.soundwalk.mock.GENRES
import com.team8.soundwalk.mock.GENRE_RULES
import com.team8.soundwalk.mock.genreName
import com.team8.soundwalk.mock.previewTrack
import com.team8.soundwalk.ui.AppViewModel
import com.team8.soundwalk.ui.components.Cover
import com.team8.soundwalk.ui.components.PageHead
import com.team8.soundwalk.ui.components.RoundButton
import com.team8.soundwalk.ui.components.SectionTitle
import com.team8.soundwalk.ui.theme.Sw

@Composable
fun GenreScreen(vm: AppViewModel) {
    val campus = vm.campus
    Column(Modifier.fillMaxSize().background(Sw.Bg).padding(top = 40.dp)) {
        PageHead("장르", vm::pop)
        LazyColumn(contentPadding = PaddingValues(bottom = 180.dp)) {
            item {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    GENRES.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            pair.forEach { g ->
                                val selected = vm.genre == g.id
                                val track = campus.previewTrack(g)
                                val playing = vm.playback.track?.id == track.id && vm.playback.playing
                                Box(
                                    Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(Sw.Surface)
                                        .let { if (selected) it.border(2.dp, Sw.Accent, RoundedCornerShape(12.dp)) else it }
                                        .clickable { vm.setGenreChoice(g.id) }
                                        .semantics(mergeDescendants = true) { this.selected = selected; contentDescription = "${g.name}, ${g.tempo}, ${g.inst}" },
                                ) {
                                    Column {
                                        Cover(track.cover, Modifier.fillMaxWidth().padding(bottom = 0.dp))
                                        Column(Modifier.padding(12.dp)) {
                                            Text(g.name, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                                            Text(g.tempo, color = Sw.Text2, fontSize = 12.sp)
                                            Text(g.inst, color = Sw.Text3, fontSize = 12.sp)
                                        }
                                    }
                                    if (selected) Icon(Icons.Filled.CheckCircle, null, tint = Sw.Accent, modifier = Modifier.padding(8.dp).size(24.dp))
                                    run {
                                        RoundButton(
                                            if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                            if (playing) "${g.name} 미리 듣기 멈춤" else "${g.name} 미리 듣기",
                                            { if (vm.playback.track?.id == track.id) vm.toggle() else vm.play(listOf(track)) },
                                            Modifier.align(Alignment.BottomEnd).padding(10.dp),
                                            container = Sw.Surface2, content = Sw.Text, size = 44.dp, iconSize = 20.dp,
                                        )
                                    }
                                }
                            }
                            if (pair.size == 1) Box(Modifier.weight(1f))
                        }
                    }
                }
            }
            item { SectionTitle("${genreName(vm.genre)}에서 들리는 것", Modifier.padding(top = 20.dp)) }
            item { Pairs(GENRE_RULES[vm.genre] ?: COMMON_RULES) }
            item { SectionTitle("모든 장르에서 같은 것", Modifier.padding(top = 12.dp)) }
            item { Pairs(COMMON_RULES) }
        }
    }
}

/** "변수 → 소리" 쌍 목록. */
@Composable
fun Pairs(pairs: List<Pair<String, String>>, modifier: Modifier = Modifier) {
    Column(modifier.padding(horizontal = 20.dp)) {
        pairs.forEach { (k, v) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                Text(k, color = Sw.Text2, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Text(v, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
            androidx.compose.material3.HorizontalDivider(color = Sw.Line)
        }
    }
}

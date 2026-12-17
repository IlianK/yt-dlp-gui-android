// Copyright (C) 2026 ilian
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.iliank.ytdlpgui.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SongSearchTest {
    private fun hit(id: String, title: String, channel: String = "Nick Cave & The Bad Seeds") =
        SearchHit(id, "https://www.youtube.com/watch?v=$id", title, channel, "4:46", "1M views", null)

    @Test
    fun shazamShareGivesTitleAndArtist() {
        val q = songQueryFrom("Red Right Hand (Single Version) [1998 Remaster] by Nick Cave & The Bad Seeds https://www.shazam.com/track/6005533/red-right-hand?referrer=share")!!
        assertEquals("Red Right Hand (Single Version) [1998 Remaster]", q.title)
        assertEquals("Nick Cave & The Bad Seeds", q.artist)
        assertTrue(q.fromShazam)
        assertEquals("Nick Cave & The Bad Seeds - Red Right Hand (Single Version) [1998 Remaster]", q.query)
    }

    @Test
    fun shazamVariants() {
        // Older wording, and the last " by " splits ("Stand by Me").
        val old = songQueryFrom("I used Shazam to discover Stand by Me by Ben E. King. https://www.shazam.com/track/123/stand-by-me")!!
        assertEquals("Stand by Me", old.title)
        assertEquals("Ben E. King", old.artist)
        // Only the link: the slug is the title.
        val bare = songQueryFrom("https://www.shazam.com/de-de/song/6005533/red-right-hand")!!
        assertEquals("red right hand", bare.title)
        assertNull(bare.artist)
        // Other languages without " by ": searched as written.
        val de = songQueryFrom("Red Right Hand von Nick Cave & The Bad Seeds https://www.shazam.com/track/6005533/red-right-hand")!!
        assertEquals("Red Right Hand von Nick Cave & The Bad Seeds", de.query)
    }

    @Test
    fun linksAreNotSearches() {
        assertNull(songQueryFrom("https://www.youtube.com/watch?v=abc"))
        assertNull(songQueryFrom("Check this out https://youtu.be/abc"))
        assertNull(songQueryFrom("   "))
        val typed = songQueryFrom("Nick Cave - Red Right Hand")!!
        assertEquals("Nick Cave - Red Right Hand", typed.query)
        assertFalse(typed.fromShazam)
        assertTrue(looksLikeBareLink("www.youtube.com/watch?v=abc"))
        assertTrue(looksLikeBareLink("youtu.be/abc"))
        assertFalse(looksLikeBareLink("Nick Cave - Red Right Hand"))
    }

    @Test
    fun rankingKeepsTheExactVersionFirstAndDropsRemixes() {
        val song = songQueryFrom("Red Right Hand (Single Version) [1998 Remaster] by Nick Cave & The Bad Seeds https://www.shazam.com/track/6005533/red-right-hand")!!
        // YouTube's real order for this search (December 2026).
        val hits = listOf(
            hit("zZI9j4oZen0", "Red Right Hand (Single Version) (1998 Remaster)"),
            hit("RrxePKps87k", "Nick Cave & The Bad Seeds - Red Right Hand (Official Video)"),
            hit("YUNFgN-Lh6c", "Nick Cave & The Bad Seeds - Red Right Hand (Official Audio)"),
            hit("Wh9ptMKheyA", "Red Right Hand (Peaky Blinders Theme) (Flood Remix)"),
            hit("e7Ugz_Vy53o", "Red Right Hand"),
        )
        assertEquals(listOf("zZI9j4oZen0", "RrxePKps87k", "YUNFgN-Lh6c", "e7Ugz_Vy53o", "Wh9ptMKheyA"), rankHits(song, hits).map { it.id })
    }

    @Test
    fun preliminaryCardCarriesWhatTheDownloadNeeds() {
        val h = hit("zZI9j4oZen0", "Red Right Hand (Single Version) (1998 Remaster)").copy(inArchive = true)
        val m = h.toPreliminaryMeta()
        assertEquals(h.url, m.url)
        assertEquals("zZI9j4oZen0", m.videoId)
        assertEquals("Nick Cave & The Bad Seeds", m.uploader)
        assertTrue(m.alreadyInArchive)
        assertEquals(3, m.formats.size)
    }

    @Test
    fun folderNamesStayInsideTheLibrary() {
        assertEquals("Pictures", safeToken("../../Pictures"))
        assertEquals("storage/emulated/0/DCIM", safeToken("/storage/emulated/0/DCIM"))
        assertEquals("Users/me", safeToken("C:\\Users\\me"))
        assertEquals("Music", safeToken("~/Music"))
        assertEquals("Documentaries/%(uploader)s", safeToken("Documentaries / %(uploader)s"))
        assertEquals("", safeToken(".."))
        assertEquals("/lib/DCIM/%(title)s.%(ext)s", outputTemplate("/lib", listOf("../../DCIM", "%(title)s")))
    }

    @Test
    fun rankingPrefersTheArtistOverCoversAndLiveTakes() {
        val song = SongQuery("Song Two", "Band", fromShazam = true)
        val hits = listOf(
            hit("a", "Song Two (Live at Somewhere)", "Band"),
            hit("b", "Song Two - cover", "Someone Else"),
            hit("c", "Song Two", "Band - Topic"),
        )
        assertEquals("c", rankHits(song, hits).first().id)
        // A live version is fine when Shazam itself heard the live one.
        val live = SongQuery("Song Two (Live)", "Band", fromShazam = true)
        assertEquals("a", rankHits(live, hits).first().id)
    }
}

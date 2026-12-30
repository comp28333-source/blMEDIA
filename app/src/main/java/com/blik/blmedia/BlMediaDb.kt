package com.blik.blmedia

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class BlMediaDb(context: Context) : SQLiteOpenHelper(context, "blmedia.db", null, 1) {
    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.enableWriteAheadLogging()
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE playlists(
            id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, url TEXT NOT NULL,
            is_built_in INTEGER DEFAULT 0, is_server INTEGER DEFAULT 0,
            last_updated INTEGER DEFAULT 0, auto_update INTEGER DEFAULT 1)""")
        db.execSQL("""CREATE TABLE iptv_channels(
            id INTEGER PRIMARY KEY AUTOINCREMENT, playlist_id INTEGER NOT NULL,
            name TEXT NOT NULL, group_title TEXT NOT NULL, logo_url TEXT NOT NULL,
            stream_url TEXT NOT NULL, tvg_id TEXT NOT NULL, is_favorite INTEGER DEFAULT 0,
            status TEXT DEFAULT 'UNKNOWN', epg_title TEXT DEFAULT '', epg_progress REAL DEFAULT 0)""")
        db.execSQL("CREATE INDEX idx_ch_pl ON iptv_channels(playlist_id)")
        db.execSQL("""CREATE TABLE vod_favorites(
            key_id TEXT PRIMARY KEY, service_id TEXT, item_id TEXT, title TEXT,
            orig_title TEXT, poster_url TEXT, year TEXT, country TEXT, genre TEXT,
            quality TEXT, media_type TEXT, page_url TEXT, rating TEXT, added_at INTEGER)""")
        db.execSQL("""CREATE TABLE watch_history(
            media_key TEXT PRIMARY KEY, title TEXT, subtitle TEXT, service_id TEXT,
            item_id TEXT, stream_url TEXT, poster_url TEXT, position_ms INTEGER DEFAULT 0,
            duration_ms INTEGER DEFAULT 0, season INTEGER DEFAULT 1, episode INTEGER DEFAULT 1,
            translation TEXT DEFAULT '', updated_at INTEGER DEFAULT 0)""")
        db.execSQL("CREATE TABLE app_settings(k TEXT PRIMARY KEY, v TEXT NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    fun getSetting(key: String, def: String = ""): String {
        readableDatabase.rawQuery("SELECT v FROM app_settings WHERE k=?", arrayOf(key)).use { c ->
            return if (c.moveToFirst()) c.getString(0) else def
        }
    }

    fun setSetting(key: String, value: String) {
        writableDatabase.insertWithOnConflict("app_settings", null,
            ContentValues().apply { put("k", key); put("v", value) },
            SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun getPlaylists(): List<IptvPlaylist> {
        val list = mutableListOf<IptvPlaylist>()
        readableDatabase.rawQuery("SELECT id,name,url,is_built_in,is_server,last_updated,auto_update FROM playlists ORDER BY is_built_in DESC, id ASC", null).use { c ->
            while (c.moveToNext()) {
                list += IptvPlaylist(c.getLong(0), c.getString(1), c.getString(2),
                    c.getInt(3) == 1, c.getInt(4) == 1, c.getLong(5), c.getInt(6) == 1)
            }
        }
        return list
    }

    fun upsertPlaylist(p: IptvPlaylist): Long {
        val cv = ContentValues().apply {
            put("name", p.name); put("url", p.url)
            put("is_built_in", if (p.isBuiltIn) 1 else 0)
            put("is_server", if (p.isServerSource) 1 else 0)
            put("last_updated", p.lastUpdated)
            put("auto_update", if (p.autoUpdate) 1 else 0)
        }
        return if (p.id > 0) {
            writableDatabase.update("playlists", cv, "id=?", arrayOf(p.id.toString())); p.id
        } else writableDatabase.insert("playlists", null, cv)
    }

    fun deletePlaylist(id: Long) {
        writableDatabase.delete("iptv_channels", "playlist_id=?", arrayOf(id.toString()))
        writableDatabase.delete("playlists", "id=?", arrayOf(id.toString()))
    }

    fun getChannels(playlistId: Long? = null): List<IptvChannel> {
        val list = mutableListOf<IptvChannel>()
        val cols = "id,playlist_id,name,group_title,logo_url,stream_url,tvg_id,is_favorite,status,epg_title,epg_progress"
        val q = if (playlistId == null) "SELECT $cols FROM iptv_channels ORDER BY id ASC"
        else "SELECT $cols FROM iptv_channels WHERE playlist_id=? ORDER BY id ASC"
        readableDatabase.rawQuery(q, playlistId?.let { arrayOf(it.toString()) }).use { c ->
            while (c.moveToNext()) {
                val st = runCatching { ChannelStatus.valueOf(c.getString(8)) }.getOrDefault(ChannelStatus.UNKNOWN)
                list += IptvChannel(c.getLong(0), c.getLong(1), c.getString(2), c.getString(3),
                    c.getString(4), c.getString(5), c.getString(6), c.getInt(7) == 1, st, c.getString(9), c.getFloat(10))
            }
        }
        return list
    }

    fun upsertChannel(ch: IptvChannel) {
        val cv = ContentValues().apply {
            put("playlist_id", ch.playlistId); put("name", ch.name); put("group_title", ch.groupTitle)
            put("logo_url", ch.logoUrl); put("stream_url", ch.streamUrl); put("tvg_id", ch.tvgId)
            put("is_favorite", if (ch.isFavorite) 1 else 0); put("status", ch.status.name)
            put("epg_title", ch.epgTitle); put("epg_progress", ch.epgProgress)
        }
        if (ch.id > 0) writableDatabase.update("iptv_channels", cv, "id=?", arrayOf(ch.id.toString()))
        else writableDatabase.insert("iptv_channels", null, cv)
    }

    fun deleteChannel(id: Long) { writableDatabase.delete("iptv_channels", "id=?", arrayOf(id.toString())) }

    fun toggleChannelFavorite(id: Long, fav: Boolean) {
        writableDatabase.update("iptv_channels", ContentValues().apply { put("is_favorite", if (fav) 1 else 0) }, "id=?", arrayOf(id.toString()))
    }

    fun updateChannelStatus(id: Long, status: ChannelStatus) {
        writableDatabase.update("iptv_channels", ContentValues().apply { put("status", status.name) }, "id=?", arrayOf(id.toString()))
    }

    fun replacePlaylistChannels(playlistId: Long, channels: List<IptvChannel>) {
        val db = writableDatabase
        val favUrls = mutableSetOf<String>()
        db.rawQuery("SELECT stream_url FROM iptv_channels WHERE playlist_id=? AND is_favorite=1", arrayOf(playlistId.toString())).use { c ->
            while (c.moveToNext()) favUrls += c.getString(0)
        }
        db.beginTransaction()
        try {
            db.delete("iptv_channels", "playlist_id=?", arrayOf(playlistId.toString()))
            for (ch in channels) {
                val cv = ContentValues().apply {
                    put("playlist_id", playlistId); put("name", ch.name); put("group_title", ch.groupTitle)
                    put("logo_url", ch.logoUrl); put("stream_url", ch.streamUrl); put("tvg_id", ch.tvgId)
                    put("is_favorite", if (ch.isFavorite || favUrls.contains(ch.streamUrl)) 1 else 0)
                    put("status", ch.status.name); put("epg_title", ch.epgTitle); put("epg_progress", ch.epgProgress)
                }
                db.insert("iptv_channels", null, cv)
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    fun getVodFavorites(): List<VodItem> {
        val list = mutableListOf<VodItem>()
        readableDatabase.rawQuery("SELECT service_id,item_id,title,orig_title,poster_url,year,country,genre,quality,media_type,page_url,rating FROM vod_favorites ORDER BY added_at DESC", null).use { c ->
            while (c.moveToNext()) {
                list += VodItem(c.getString(0), c.getString(1), c.getString(2), c.getString(3),
                    c.getString(4), c.getString(5), c.getString(6), c.getString(7),
                    c.getString(8), c.getString(9), c.getString(10), c.getString(11))
            }
        }
        return list
    }

    fun isVodFavorite(serviceId: String, itemId: String): Boolean {
        readableDatabase.rawQuery("SELECT 1 FROM vod_favorites WHERE key_id=?", arrayOf("$serviceId:$itemId")).use { return it.moveToFirst() }
    }

    fun toggleVodFavorite(item: VodItem): Boolean {
        val key = "${item.serviceId}:${item.id}"
        return if (isVodFavorite(item.serviceId, item.id)) {
            writableDatabase.delete("vod_favorites", "key_id=?", arrayOf(key)); false
        } else {
            writableDatabase.insertWithOnConflict("vod_favorites", null, ContentValues().apply {
                put("key_id", key); put("service_id", item.serviceId); put("item_id", item.id)
                put("title", item.title); put("orig_title", item.origTitle); put("poster_url", item.posterUrl)
                put("year", item.year); put("country", item.country); put("genre", item.genre)
                put("quality", item.quality); put("media_type", item.mediaType); put("page_url", item.pageUrl)
                put("rating", item.rating); put("added_at", System.currentTimeMillis())
            }, SQLiteDatabase.CONFLICT_REPLACE); true
        }
    }

    fun getHistory(): List<WatchHistoryItem> {
        val list = mutableListOf<WatchHistoryItem>()
        readableDatabase.rawQuery("SELECT media_key,title,subtitle,service_id,item_id,stream_url,poster_url,position_ms,duration_ms,season,episode,translation,updated_at FROM watch_history ORDER BY updated_at DESC LIMIT 200", null).use { c ->
            while (c.moveToNext()) {
                list += WatchHistoryItem(c.getString(0), c.getString(1), c.getString(2), c.getString(3),
                    c.getString(4), c.getString(5), c.getString(6), c.getLong(7), c.getLong(8),
                    c.getInt(9), c.getInt(10), c.getString(11), c.getLong(12))
            }
        }
        return list
    }

    fun getPositionMs(mediaKey: String): Long {
        readableDatabase.rawQuery("SELECT position_ms FROM watch_history WHERE media_key=?", arrayOf(mediaKey)).use {
            return if (it.moveToFirst()) it.getLong(0) else 0L
        }
    }

    fun saveProgress(item: WatchHistoryItem) {
        writableDatabase.insertWithOnConflict("watch_history", null, ContentValues().apply {
            put("media_key", item.mediaKey); put("title", item.title); put("subtitle", item.subtitle)
            put("service_id", item.serviceId); put("item_id", item.itemId); put("stream_url", item.streamUrl)
            put("poster_url", item.posterUrl); put("position_ms", item.positionMs); put("duration_ms", item.durationMs)
            put("season", item.season); put("episode", item.episode); put("translation", item.translation)
            put("updated_at", System.currentTimeMillis())
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun clearHistory() { writableDatabase.delete("watch_history", null, null) }
}

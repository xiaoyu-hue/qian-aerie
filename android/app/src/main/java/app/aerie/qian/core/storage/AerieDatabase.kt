// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.storage

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * 本地 SQLite 数据库：消息信封、发件箱与相册收藏/隐藏标记。
 * 不引入 Room（见 ADR-011），表结构与查询集中在各 Store 内，迁移由旧 JSON 文件一次性完成。
 */
class AerieDatabase(context: Context) :
    SQLiteOpenHelper(context.applicationContext, NAME, null, VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE envelopes (" +
                "id INTEGER PRIMARY KEY, " +
                "client_msg_id TEXT NOT NULL, " +
                "sender_id TEXT NOT NULL, " +
                "kind TEXT NOT NULL, " +
                "ciphertext TEXT NOT NULL, " +
                "aad TEXT NOT NULL, " +
                "created_at INTEGER NOT NULL, " +
                "self_ciphertext TEXT NOT NULL DEFAULT '')",
        )
        db.execSQL(
            "CREATE TABLE outbox (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "client_msg_id TEXT NOT NULL, " +
                "kind TEXT NOT NULL, " +
                "aad TEXT NOT NULL, " +
                "ciphertext TEXT NOT NULL, " +
                "self_ciphertext TEXT NOT NULL, " +
                "attempts INTEGER NOT NULL DEFAULT 0, " +
                "next_retry_at INTEGER NOT NULL DEFAULT 0, " +
                "media_id TEXT NOT NULL DEFAULT '', " +
                "width INTEGER NOT NULL DEFAULT 0, " +
                "height INTEGER NOT NULL DEFAULT 0, " +
                "file_key_sealed TEXT NOT NULL DEFAULT '', " +
                "file_iv_sealed TEXT NOT NULL DEFAULT '', " +
                "file_key TEXT NOT NULL DEFAULT '', " +
                "file_iv TEXT NOT NULL DEFAULT '', " +
                "permanent INTEGER NOT NULL DEFAULT 0, " +
                "has_location INTEGER NOT NULL DEFAULT 0)",
        )
        db.execSQL("CREATE INDEX idx_outbox_client ON outbox(client_msg_id)")
        db.execSQL(
            "CREATE TABLE album_flags (" +
                "kind TEXT NOT NULL, " +
                "media_id TEXT NOT NULL, " +
                "PRIMARY KEY (kind, media_id))",
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE outbox ADD COLUMN has_location INTEGER NOT NULL DEFAULT 0")
        }
    }

    companion object {
        const val NAME = "aerie.db"
        const val VERSION = 2
    }
}

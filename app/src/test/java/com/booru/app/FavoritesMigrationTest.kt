package com.booru.app

import androidx.sqlite.db.SupportSQLiteDatabase
import com.booru.app.data.db.AppDatabase
import com.booru.app.data.db.FavoriteEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy
import java.sql.Connection
import java.sql.DriverManager

class FavoritesMigrationTest {

    private fun createSupportDb(conn: Connection): SupportSQLiteDatabase {
        return Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            if (method.name == "execSQL") {
                val sql = args[0] as String
                conn.createStatement().use { it.execute(sql) }
                null
            } else {
                null
            }
        } as SupportSQLiteDatabase
    }

    private fun createV1Table(conn: Connection) {
        conn.createStatement().use { stmt ->
            stmt.execute(
                """
                CREATE TABLE favorites (
                    url TEXT NOT NULL PRIMARY KEY,
                    id TEXT NOT NULL,
                    preview TEXT NOT NULL,
                    sample TEXT NOT NULL,
                    tags TEXT NOT NULL,
                    score INTEGER NOT NULL,
                    source TEXT NOT NULL,
                    rating TEXT NOT NULL,
                    width INTEGER NOT NULL,
                    height INTEGER NOT NULL,
                    createdAt INTEGER NOT NULL,
                    savedAt INTEGER NOT NULL
                )
                """.trimIndent()
            )
        }
    }

    @Test
    fun sourceKeyMigrationPreservesNewestMetadata() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { connection ->
            connection.createStatement().use { statement ->
                statement.execute("CREATE TABLE favorites (mediaKey TEXT PRIMARY KEY, savedAt INTEGER NOT NULL)")
                statement.execute(
                    "INSERT INTO favorites VALUES ('yande.re_1', 10), ('yande_1', 20), ('yande.re_2', 30), ('yande_2', 15)"
                )
            }

            AppDatabase.MIGRATION_2_3.migrate(createSupportDb(connection))

            connection.createStatement().use { statement ->
                statement.executeQuery("SELECT mediaKey, savedAt FROM favorites ORDER BY mediaKey").use { rows ->
                    val favorites = buildMap {
                        while (rows.next()) put(rows.getString(1), rows.getInt(2))
                    }
                    assertEquals(mapOf("yande_1" to 20, "yande_2" to 30), favorites)
                }
            }
        }
    }

    @Test
    fun testEmptyDatabaseMigrationV1ToV2() {
        val conn = DriverManager.getConnection("jdbc:sqlite::memory:")
        createV1Table(conn)

        val db = createSupportDb(conn)
        AppDatabase.MIGRATION_1_2.migrate(db)

        conn.createStatement().use { stmt ->
            val rs = stmt.executeQuery("SELECT COUNT(*) FROM favorites")
            assertTrue(rs.next())
            assertEquals(0, rs.getInt(1))
        }
        conn.close()
    }

    @Test
    fun testOneFavoriteMigrationV1ToV2() {
        val conn = DriverManager.getConnection("jdbc:sqlite::memory:")
        createV1Table(conn)

        conn.createStatement().use { stmt ->
            stmt.execute(
                """
                INSERT INTO favorites VALUES (
                    'https://example.com/img1.jpg',
                    '100',
                    'https://example.com/p1.jpg',
                    'https://example.com/s1.jpg',
                    'vocaloid miku',
                    50,
                    'Gelbooru',
                    's',
                    1920,
                    1080,
                    1700000000,
                    1700000010
                )
                """.trimIndent()
            )
        }

        val db = createSupportDb(conn)
        AppDatabase.MIGRATION_1_2.migrate(db)

        conn.createStatement().use { stmt ->
            val rs = stmt.executeQuery("SELECT mediaKey, url, id, source, score, tags FROM favorites")
            assertTrue(rs.next())
            assertEquals("gelbooru_100", rs.getString("mediaKey"))
            assertEquals("https://example.com/img1.jpg", rs.getString("url"))
            assertEquals("100", rs.getString("id"))
            assertEquals("Gelbooru", rs.getString("source"))
            assertEquals(50, rs.getInt("score"))
            assertEquals("vocaloid miku", rs.getString("tags"))
        }
        conn.close()
    }

    @Test
    fun testManyFavoritesAndSamePostIdFromDifferentSourcesMigrationV1ToV2() {
        val conn = DriverManager.getConnection("jdbc:sqlite::memory:")
        createV1Table(conn)

        conn.createStatement().use { stmt ->
            stmt.execute(
                """
                INSERT INTO favorites VALUES
                ('https://gelbooru.com/42.jpg', '42', 'p1', 's1', 'tag1', 10, 'Gelbooru', 's', 100, 100, 1000, 1001),
                ('https://rule34.xxx/42.jpg', '42', 'p2', 's2', 'tag2', 20, 'Rule34', 'e', 200, 200, 2000, 2001),
                ('https://safebooru.org/42.jpg', '42', 'p3', 's3', 'tag3', 30, 'Safebooru', 's', 300, 300, 3000, 3001),
                ('https://yande.re/999.jpg', '999', 'p4', 's4', 'tag4', 40, '  YANDE  ', 'q', 400, 400, 4000, 4001),
                ('https://custom.com/nodate.png', '', 'p5', 's5', 'tag5', 5, '', 'u', 500, 500, 5000, 5001)
                """.trimIndent()
            )
        }

        val db = createSupportDb(conn)
        AppDatabase.MIGRATION_1_2.migrate(db)

        val retrieved = mutableMapOf<String, String>()
        conn.createStatement().use { stmt ->
            val rs = stmt.executeQuery("SELECT mediaKey, url, id, source FROM favorites")
            while (rs.next()) {
                retrieved[rs.getString("mediaKey")] = rs.getString("source")
            }
        }

        assertEquals(5, retrieved.size)
        assertTrue(retrieved.containsKey("gelbooru_42"))
        assertTrue(retrieved.containsKey("rule34_42"))
        assertTrue(retrieved.containsKey("safebooru_42"))
        assertTrue(retrieved.containsKey("yande_999"))
        assertTrue(retrieved.containsKey("https://custom.com/nodate.png"))

        conn.close()
    }

    @Test
    fun testRemoteMediaToFavoriteEntityAndBackPreservesAllFields() {
        val original = RemoteMedia(
            id = "123456",
            url = "https://example.com/images/full/123456.png",
            preview = "https://example.com/thumbnails/123456.jpg",
            sample = "https://example.com/samples/123456.jpg",
            tags = "hatsunemiku vocaloid anime high_res",
            score = 150,
            source = "Gelbooru",
            rating = "s",
            width = 1920,
            height = 1080,
            createdAt = 1787927530L
        )

        val entity = FavoriteEntity.fromRemoteMedia(original)
        assertEquals(original.url, entity.url)
        assertEquals(original.id, entity.id)
        assertEquals(original.preview, entity.preview)
        assertEquals(original.sample, entity.sample)
        assertEquals(original.tags, entity.tags)
        assertEquals(original.score, entity.score)
        assertEquals(original.source, entity.source)
        assertEquals(original.rating, entity.rating)
        assertEquals(original.width, entity.width)
        assertEquals(original.height, entity.height)
        assertEquals(original.createdAt, entity.createdAt)

        val convertedBack = entity.toRemoteMedia()
        assertEquals(original.url, convertedBack.url)
        assertEquals(original.id, convertedBack.id)
        assertEquals(original.preview, convertedBack.preview)
        assertEquals(original.sample, convertedBack.sample)
        assertEquals(original.tags, convertedBack.tags)
        assertEquals(original.score, convertedBack.score)
        assertEquals(original.source, convertedBack.source)
        assertEquals(original.rating, convertedBack.rating)
        assertEquals(original.width, convertedBack.width)
        assertEquals(original.height, convertedBack.height)
        assertEquals(original.createdAt, convertedBack.createdAt)
        assertEquals(listOf("hatsunemiku", "vocaloid", "anime", "high_res"), convertedBack.tagList)
    }

    @Test
    fun testDeduplicationByMediaKey() {
        val fav1 = RemoteMedia(
            id = "1",
            url = "https://example.com/same_url.jpg",
            preview = "https://example.com/p1.jpg",
            tags = "tag1",
            score = 10,
            source = "Rule34",
            rating = "e"
        )
        val fav2 = RemoteMedia(
            id = "1",
            url = "https://example.com/diff_url.jpg",
            preview = "https://example.com/p2.jpg",
            tags = "tag1 tag2",
            score = 20,
            source = "Rule34",
            rating = "e"
        )
        val favDiffSource = RemoteMedia(
            id = "1",
            url = "https://example.com/diff_url.jpg",
            preview = "https://example.com/p2.jpg",
            tags = "tag1 tag2",
            score = 20,
            source = "Gelbooru",
            rating = "s"
        )

        assertEquals(fav1.mediaKey, fav2.mediaKey)
        assertNotEquals(fav1.mediaKey, favDiffSource.mediaKey)

        val map = listOf(fav1, fav2, favDiffSource).associateBy { it.mediaKey }
        assertEquals(2, map.size)
        assertTrue(map.containsKey("rule34_1"))
        assertTrue(map.containsKey("gelbooru_1"))
    }
}

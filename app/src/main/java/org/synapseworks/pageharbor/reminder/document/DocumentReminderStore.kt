package org.synapseworks.pageharbor.reminder.document

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import org.synapseworks.pageharbor.library.LibraryDatabase
import org.synapseworks.pageharbor.library.LibraryPageEntity
import java.time.LocalDate

@Entity(tableName = "document_date_reminders", primaryKeys = ["pageId", "sourceLine"],
    foreignKeys = [ForeignKey(entity = LibraryPageEntity::class, parentColumns = ["page_id"],
        childColumns = ["pageId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["delivered","day"])])
data class DocumentReminder(val pageId: String, val sourceLine: String, val kind: String, val day: Long, val delivered: Boolean = false)

data class SavedReminder(@Embedded val reminder: DocumentReminder, val title: String, val documentId: String, val position: Int)
data class ReminderClock(val nextDay: Long?, val deliveredCount: Long)
private const val SAVED = """SELECT r.*,d.title,p.document_id AS documentId,p.page_position AS position
    FROM document_date_reminders r JOIN library_pages p ON r.pageId=p.page_id
    JOIN library_documents d ON d.document_id=p.document_id WHERE d.library_state='ACTIVE' """
private const val CLOCK = """SELECT MIN(CASE WHEN delivered=0 THEN day END) AS nextDay,
    COUNT(CASE WHEN delivered=1 THEN 1 END) AS deliveredCount FROM document_date_reminders"""

@Dao
interface DocumentReminderDao {
    @Query("SELECT EXISTS(SELECT 1 FROM library_pages p JOIN library_documents d ON d.document_id=p.document_id WHERE p.page_id=:page AND d.document_id=:id AND d.library_state='ACTIVE')")
    suspend fun activePage(id: String, page: String): Boolean
    @Query("SELECT COUNT(*) FROM document_date_reminders")
    fun count(): Flow<Int>
    @Query(SAVED + "ORDER BY r.day,d.title,p.page_position,r.sourceLine")
    fun all(): Flow<List<SavedReminder>>
    @Query(SAVED + "AND p.document_id=:id ORDER BY r.day,p.page_position,r.sourceLine")
    fun forDocument(id: String): Flow<List<SavedReminder>>
    @Query("SELECT * FROM document_date_reminders WHERE pageId=:page AND sourceLine=:line")
    suspend fun find(page: String, line: String): DocumentReminder?
    @Upsert suspend fun put(row: DocumentReminder)
    @Delete suspend fun delete(row: DocumentReminder)
    @Query(CLOCK) suspend fun clock(): ReminderClock
    @Query(CLOCK) fun watchClock(): Flow<ReminderClock>
    @Query("UPDATE document_date_reminders SET delivered=1 WHERE delivered=0 AND day<=:through")
    suspend fun markDelivered(through: Long)
}

internal val MIGRATION_11_12 = object : Migration(11,12) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE document_date_reminders (pageId TEXT NOT NULL, sourceLine TEXT NOT NULL,
            kind TEXT NOT NULL, day INTEGER NOT NULL, delivered INTEGER NOT NULL, PRIMARY KEY(pageId,sourceLine),
            FOREIGN KEY(pageId) REFERENCES library_pages(page_id) ON UPDATE NO ACTION ON DELETE CASCADE)""")
        db.execSQL("CREATE INDEX index_document_date_reminders_delivered_day ON document_date_reminders(delivered,day)")
    }
}

internal class DocumentReminderStore(private val db: LibraryDatabase, private val offer: org.synapseworks.pageharbor.premium.FoundingOffer?) {
    val reminders = db.documentReminders()

    suspend fun suggestions(id: String): List<ReminderEvidence> =
        db.libraryDao().paperworkSource(id).flatMap { ReminderDates.evidence(it.pageId,it.position,it.text) }

    suspend fun confirm(id: String, evidence: ReminderEvidence, day: LocalDate, previous: DocumentReminder?): Boolean =
        db.withTransaction {
            if (day < LocalDate.now()) return@withTransaction false
            if (!reminders.activePage(id,evidence.pageId)) return@withTransaction false
            val current = reminders.find(evidence.pageId,evidence.line)
            if (current?.day != previous?.day) return@withTransaction false
            if (previous == null && evidence !in suggestions(id)) return@withTransaction false
            if (current == null) offer?.requireNewWork()
            if (current?.day != day.toEpochDay()) {
                reminders.put(DocumentReminder(evidence.pageId,evidence.line,evidence.kind.name,day.toEpochDay()))
            }
            true
        }

    suspend fun cancel(row: DocumentReminder): Boolean = db.withTransaction {
        val current = reminders.find(row.pageId,row.sourceLine) ?: return@withTransaction true
        if (current.day != row.day) return@withTransaction false
        reminders.delete(current)
        true
    }
}

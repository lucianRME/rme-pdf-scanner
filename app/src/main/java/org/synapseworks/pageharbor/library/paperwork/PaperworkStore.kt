package org.synapseworks.pageharbor.library.paperwork

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import org.synapseworks.pageharbor.library.*
import org.synapseworks.pageharbor.library.organization.OrganizationQueries

@Entity(tableName = "library_paperwork_links", primaryKeys = ["firstId","secondId"],
    foreignKeys = [
        ForeignKey(entity = LibraryDocumentEntity::class, parentColumns = ["document_id"], childColumns = ["firstId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = LibraryDocumentEntity::class, parentColumns = ["document_id"], childColumns = ["secondId"], onDelete = ForeignKey.CASCADE),
    ], indices = [Index("secondId")])
data class PaperworkLink(val firstId: String, val secondId: String) {
    companion object {
        fun between(a: String, b: String): PaperworkLink {
            require(a != b)
            return PaperworkLink(minOf(a,b), maxOf(a,b))
        }
    }
}

internal val MIGRATION_10_11 = object : Migration(10,11) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE library_paperwork_links (firstId TEXT NOT NULL, secondId TEXT NOT NULL,
            PRIMARY KEY(firstId,secondId), FOREIGN KEY(firstId) REFERENCES library_documents(document_id) ON DELETE CASCADE,
            FOREIGN KEY(secondId) REFERENCES library_documents(document_id) ON DELETE CASCADE)""")
        db.execSQL("CREATE INDEX index_library_paperwork_links_secondId ON library_paperwork_links(secondId)")
    }
}

data class PaperworkPartner(val id: String, val title: String)
data class PaperworkBackupRow(val id: String, val otherId: String)
private const val PARTNERS = """SELECT firstId AS id,secondId AS otherId FROM library_paperwork_links
    UNION ALL SELECT secondId AS id,firstId AS otherId FROM library_paperwork_links"""
private const val PAGES = """SELECT d.document_id AS documentId,d.title,p.page_id AS pageId,p.page_position AS position,
    substr(c.effective_text,1,8192) AS text FROM library_pages p JOIN library_documents d ON d.document_id=p.document_id
    JOIN library_page_search_content_v3 c ON c.page_id=p.page_id AND length(c.effective_text) <= 8192 """

abstract class PaperworkQueries : OrganizationQueries() {
    @Query("SELECT d.document_id AS id,d.title FROM (" + PARTNERS + ") l JOIN library_documents d ON d.document_id=l.otherId JOIN library_documents s ON s.document_id=l.id WHERE l.id=:id AND s.library_state='ACTIVE' AND d.library_state='ACTIVE' ORDER BY d.title,d.document_id")
    abstract suspend fun paperworkPartners(id: String): List<PaperworkPartner>

    @Query("SELECT l.id AS id,l.otherId AS otherId FROM (" + PARTNERS + ") l JOIN library_documents d ON d.document_id=l.id JOIN library_documents t ON t.document_id=l.otherId WHERE d.row_id>:after AND d.row_id<=:through AND d.library_state='ACTIVE' AND t.library_state='ACTIVE'")
    abstract suspend fun paperworkBackupRows(after: Long, through: Long): List<PaperworkBackupRow>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertPaperworkLink(link: PaperworkLink): Long
    @Delete abstract suspend fun deletePaperworkLink(link: PaperworkLink): Int
    @Query("SELECT COUNT(*) FROM library_paperwork_links WHERE firstId=:id OR secondId=:id")
    abstract suspend fun paperworkLinkCount(id: String): Int
    @Query(PAGES + "WHERE d.library_state='ACTIVE' AND d.document_id=:id ORDER BY p.page_position LIMIT 8")
    internal abstract suspend fun paperworkSource(id: String): List<PaperworkPage>
    @Query(PAGES + "JOIN library_page_search_v3 ON library_page_search_v3.rowid=c.rowid WHERE d.library_state='ACTIVE' AND d.document_id!=:id AND library_page_search_v3 MATCH :fts ORDER BY d.modified_at DESC,p.page_id LIMIT 24")
    internal abstract suspend fun paperworkCandidates(id: String, fts: String): List<PaperworkPage>
    @Query(PAGES + "WHERE d.library_state='ACTIVE' AND p.page_id=:pageId")
    internal abstract suspend fun paperworkPage(pageId: String): PaperworkPage?
    @Query("SELECT d.document_id FROM library_documents d JOIN library_document_origins o ON o.document_id=d.document_id WHERE d.pending_operation_id=:operation AND d.library_state='PENDING' AND o.source_document_id=:sourceId")
    abstract suspend fun pendingPaperworkTarget(operation: String, sourceId: String): String?
}

internal data class PaperworkReview(val linked: List<PaperworkPartner>, val suggestions: List<PaperworkSuggestion>)

internal class PaperworkStore(private val db: LibraryDatabase, private val offer: org.synapseworks.pageharbor.premium.FoundingOffer?) {
    private val dao = db.libraryDao()

    suspend fun review(id: String): PaperworkReview = db.withTransaction {
        val linked = dao.paperworkPartners(id)
        val found = linked.mapTo(mutableSetOf()) { it.id }
        val results = mutableListOf<PaperworkSuggestion>()
        val candidates = mutableMapOf<String,List<PaperworkPage>>()
        for (source in dao.paperworkSource(id)) {
            for (ref in PaperworkMatch.references(source.text)) {
                val query = ref.value.toFtsPrefixQuery() ?: continue
                if (query !in candidates && candidates.size >= 12) continue
                for (other in candidates.getOrPut(query) { dao.paperworkCandidates(id,query) }) {
                    if (other.documentId in found) continue
                    val match = PaperworkMatch.compare(source, other) ?: continue
                    found += other.documentId
                    results += match
                    if (results.size == 8) return@withTransaction PaperworkReview(linked,results)
                }
            }
        }
        PaperworkReview(linked,results)
    }

    suspend fun confirm(shown: PaperworkSuggestion): Boolean = LibraryOperationCoordinator.gate.withMutation {
        db.withTransaction {
            val source = dao.paperworkPage(shown.pageId) ?: return@withTransaction false
            val other = dao.paperworkPage(shown.otherPageId) ?: return@withTransaction false
            if (PaperworkMatch.compare(source,other) != shown) return@withTransaction false
            if (dao.paperworkPartners(source.documentId).any { it.id == other.documentId }) return@withTransaction true
            if (dao.paperworkLinkCount(source.documentId) >= 32 || dao.paperworkLinkCount(other.documentId) >= 32) return@withTransaction false
            offer?.requireNewWork()
            if (dao.insertPaperworkLink(PaperworkLink.between(source.documentId,other.documentId)) != -1L)
                dao.bumpLibraryRevision(System.currentTimeMillis())
            true
        }
    }

    suspend fun unlink(id: String, other: String) = LibraryOperationCoordinator.gate.withMutation {
        db.withTransaction {
            if (dao.deletePaperworkLink(PaperworkLink.between(id,other)) != 0)
                dao.bumpLibraryRevision(System.currentTimeMillis())
        }
    }
}

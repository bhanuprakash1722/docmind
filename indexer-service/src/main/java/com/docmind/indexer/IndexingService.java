package com.docmind.indexer;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Turns a created document into stored, embedded chunks. Chunk ids are derived from
 * (documentId, chunkIndex), so processing the same event twice (Kafka redelivery)
 * rewrites the same rows instead of duplicating them.
 *
 * <p>An event can outlive its document: a document created and deleted while the event is
 * still in the topic would otherwise be indexed into chunks for a document search can never
 * return, and the delete already ran, so nothing would ever remove them. The service asks
 * whether the document still exists before spending an embedding pass on it, and the insert
 * itself carries the same condition so a delete landing mid-flight cannot resurrect rows.
 */
@Service
public class IndexingService {

    private static final Logger log = LoggerFactory.getLogger(IndexingService.class);

    private final TextChunker chunker = new TextChunker();
    private final KeywordExtractor keywordExtractor = new KeywordExtractor();
    private final ChunkStore store;
    private final Embedder embedder;

    public IndexingService(ChunkStore store, Embedder embedder) {
        this.store = store;
        this.embedder = embedder;
    }

    /** Indexes the document and returns the number of chunks stored. */
    public int index(DocumentCreatedEvent event) {
        if (!store.documentExists(event.documentId())) {
            log.info("Skipping document {}: it was deleted before its event was processed",
                    event.documentId());
            return 0;
        }
        List<TextChunk> chunks = chunker.chunk(event.body());
        if (chunks.isEmpty()) {
            return 0;
        }
        List<ChunkRecord> records = chunks.stream()
                .map(c -> new ChunkRecord(chunkId(event.documentId(), c.index()), event.documentId(),
                        c.index(), c.text()))
                .toList();
        store.saveAll(records);
        List<float[]> vectors = embedder.embedAll(records.stream().map(ChunkRecord::content).toList());
        store.saveEmbeddings(records, vectors);
        store.saveKeywords(records,
                records.stream().map(r -> keywordExtractor.extract(r.content())).toList());
        return records.size();
    }

    static UUID chunkId(UUID documentId, int chunkIndex) {
        return UUID.nameUUIDFromBytes((documentId + ":" + chunkIndex).getBytes(StandardCharsets.UTF_8));
    }
}

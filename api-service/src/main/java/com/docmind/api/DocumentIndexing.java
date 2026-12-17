package com.docmind.api;

/**
 * How far indexing has got for one document: how many chunks exist and how many of them
 * carry an embedding. {@code ready} is true when there is at least one chunk and all of
 * them are embedded, which is the state semantic and hybrid search need. It is a record
 * component rather than a derived method so it appears in the JSON response.
 */
public record DocumentIndexing(int chunks, int embeddedChunks, boolean ready) {

    public DocumentIndexing(int chunks, int embeddedChunks) {
        this(chunks, embeddedChunks, chunks > 0 && embeddedChunks == chunks);
    }
}

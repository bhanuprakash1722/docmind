CREATE EXTENSION IF NOT EXISTS vector;

-- One row per document chunk. embedding stays NULL until the indexer computes it
-- (384 dimensions = sentence-transformers/all-MiniLM-L6-v2 output size).
CREATE TABLE IF NOT EXISTS chunks (
    id UUID PRIMARY KEY,
    document_id UUID NOT NULL,
    chunk_index INTEGER NOT NULL,
    content TEXT NOT NULL,
    embedding vector(384),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (document_id, chunk_index)
);

CREATE INDEX IF NOT EXISTS chunks_document_id_idx ON chunks (document_id);

-- Extractive keyword tags per chunk, written by the indexer (Day 17). The ALTER upgrades
-- databases created before this column existed.
ALTER TABLE chunks ADD COLUMN IF NOT EXISTS keywords TEXT[] NOT NULL DEFAULT '{}';

-- Keyword filtering (Day 20) asks whether a chunk's tags overlap a filter array; a GIN
-- index answers that without scanning every chunk.
CREATE INDEX IF NOT EXISTS chunks_keywords_gin ON chunks USING GIN (keywords);

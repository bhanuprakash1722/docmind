package com.docmind.api;

/**
 * The shape of the stored index: how many documents exist, how many chunks they were split
 * into, how many chunks carry an embedding, and how many carry extractive keyword tags.
 * One query answers all four, so it is cheap enough to expose as a plain endpoint.
 */
public record StatsResponse(int documents, int chunks, int embeddedChunks, int chunksWithKeywords) {
}

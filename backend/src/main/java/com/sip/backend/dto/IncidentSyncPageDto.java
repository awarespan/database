package com.sip.backend.dto;

import java.util.List;

/** Cursor-based incident delta page for reliable mobile catch-up. */
public class IncidentSyncPageDto {
    public List<IncidentDto> items;
    public String nextCursor;
    public boolean hasMore;

    public IncidentSyncPageDto() {}

    public IncidentSyncPageDto(List<IncidentDto> items, String nextCursor, boolean hasMore) {
        this.items = items;
        this.nextCursor = nextCursor;
        this.hasMore = hasMore;
    }
}

/**
 * Copyright © 2016-2025 The Thingsboard Authors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.thingsboard.server.service.membership;

import org.thingsboard.server.common.data.page.PageData;
import org.thingsboard.server.common.data.page.PageLink;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Predicate;

/**
 * Re-pages a customer-scoped list for device-restricted users: scans the underlying query
 * (keeping its filters and sort order), keeps the allowed items and returns the requested page.
 */
public final class RestrictedPaging {

    private static final int SCAN_PAGE_SIZE = 1000;
    private static final int MAX_SCANNED = 50_000;

    private RestrictedPaging() {
    }

    /**
     * @param fetch fetches one page of the underlying query: (pageSize, pageIndex) -> page
     */
    public static <T> PageData<T> filter(PageLink requested, BiFunction<Integer, Integer, PageData<T>> fetch, Predicate<T> allowed) {
        List<T> matching = new ArrayList<>();
        int pageIndex = 0;
        int scanned = 0;
        PageData<T> page;
        do {
            page = fetch.apply(SCAN_PAGE_SIZE, pageIndex++);
            if (page == null) {
                break;
            }
            for (T item : page.getData()) {
                if (allowed.test(item)) {
                    matching.add(item);
                }
            }
            scanned += page.getData().size();
        } while (page.hasNext() && scanned < MAX_SCANNED);

        int pageSize = Math.max(1, requested.getPageSize());
        int from = requested.getPage() * pageSize;
        List<T> data = from >= matching.size() ? List.of() : matching.subList(from, Math.min(matching.size(), from + pageSize));
        int totalPages = (int) Math.ceil((double) matching.size() / pageSize);
        return new PageData<>(new ArrayList<>(data), totalPages, matching.size(), from + pageSize < matching.size());
    }
}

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

import org.junit.jupiter.api.Test;
import org.thingsboard.server.common.data.page.PageData;
import org.thingsboard.server.common.data.page.PageLink;

import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class RestrictedPagingTest {

    private final List<Integer> source = IntStream.range(0, 2500).boxed().toList();

    private PageData<Integer> fetch(int size, int page) {
        int from = page * size;
        List<Integer> data = from >= source.size() ? List.of() : source.subList(from, Math.min(source.size(), from + size));
        return new PageData<>(data, (source.size() + size - 1) / size, source.size(), from + size < source.size());
    }

    @Test
    void keepsOrderAndPagesFilteredItems() {
        // keep multiples of 10 -> 250 items across 3 scanned pages
        PageData<Integer> page = RestrictedPaging.filter(new PageLink(20, 1), this::fetch, i -> i % 10 == 0);
        assertThat(page.getTotalElements()).isEqualTo(250);
        assertThat(page.getTotalPages()).isEqualTo(13);
        assertThat(page.getData()).hasSize(20).first().isEqualTo(200);
        assertThat(page.hasNext()).isTrue();
    }

    @Test
    void lastAndOutOfRangePages() {
        PageData<Integer> last = RestrictedPaging.filter(new PageLink(100, 2), this::fetch, i -> i % 10 == 0);
        assertThat(last.getData()).hasSize(50);
        assertThat(last.hasNext()).isFalse();
        PageData<Integer> beyond = RestrictedPaging.filter(new PageLink(100, 9), this::fetch, i -> i % 10 == 0);
        assertThat(beyond.getData()).isEmpty();
    }
}

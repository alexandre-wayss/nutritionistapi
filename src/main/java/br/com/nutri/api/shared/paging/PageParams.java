package br.com.nutri.api.shared.paging;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/** Limites de paginação usados em toda a API (RNF-02). */
public final class PageParams {

    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 100;

    private PageParams() {}

    /** Os controllers já validam os limites; o clamp aqui é uma segunda proteção. */
    public static Pageable of(int page, int size, Sort sort) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.clamp(size, 1, MAX_SIZE);
        return PageRequest.of(safePage, safeSize, sort);
    }
}

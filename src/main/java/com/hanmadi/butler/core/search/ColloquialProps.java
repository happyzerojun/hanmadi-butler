package com.hanmadi.butler.core.search;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 구어·줄임말 처리(실험 E9). 둘 다 seed/search의 별도 목록 파일을 읽을지 정한다.
 * userdict: userdict_colloquial.txt를 Nori 사용자 사전에 더한다(E9b, "이삿날"이 "삿·날"로 쪼개지지 않게).
 * synonyms: synonyms_colloquial.txt의 한 방향 동의어(구어 → 문서 표현)를 쓴다(E9c).
 */
@ConfigurationProperties(prefix = "app.search.colloquial")
public record ColloquialProps(boolean userdict, boolean synonyms) {
}

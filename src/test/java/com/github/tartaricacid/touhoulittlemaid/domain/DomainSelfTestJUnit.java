package com.github.tartaricacid.touhoulittlemaid.domain;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Gradle {@code test} 任务与零依赖自测之间的桥。
 *
 * <p>{@link DomainSelfTest} 刻意不依赖 JUnit，好让 {@code tools/verify-core.sh}
 * 在没有 Gradle、没有网络的环境里也能编译并跑完 117 项断言。
 * 但 Gradle 9 的 {@code test} 任务要求至少发现一个 JUnit 测试，
 * 因此这里只做一件事：调用同一份 {@code runAll()}，让 117 项断言
 * 在 IDE / CI / {@code ./gradlew build} 里也真实执行。
 *
 * <p>新增断言继续写在 {@link DomainSelfTest} 即可，两端自动同步。
 */
class DomainSelfTestJUnit {

    @Test
    void coreDomainLayerPasses() {
        assertEquals(0, DomainSelfTest.runAll(), "核心领域层自测应全部通过");
    }
}

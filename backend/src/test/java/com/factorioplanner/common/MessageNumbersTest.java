package com.factorioplanner.common;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MessageNumbersTest {

    @Test
    void numbersInMessagesUsePolishNotationWithoutTrailingZeros() {
        assertThat(MessageNumbers.percent(1)).isEqualTo("100%");
        assertThat(MessageNumbers.percent(0.9754)).isEqualTo("97,5%");
        assertThat(MessageNumbers.decimal(2.354)).isEqualTo("2,35");
    }
}

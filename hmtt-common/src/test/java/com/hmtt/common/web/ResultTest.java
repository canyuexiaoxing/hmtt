package com.hmtt.common.web;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ResultTest {

    @Test
    void successShouldContainDefaultSuccessCodeMessageAndData() {
        Result<String> result = Result.success("ok");

        assertThat(result.getCode()).isEqualTo(0);
        assertThat(result.getMessage()).isEqualTo("success");
        assertThat(result.getData()).isEqualTo("ok");
    }

    @Test
    void failureShouldContainGivenCodeAndMessageWithoutData() {
        Result<Void> result = Result.failure(400, "bad request");

        assertThat(result.getCode()).isEqualTo(400);
        assertThat(result.getMessage()).isEqualTo("bad request");
        assertThat(result.getData()).isNull();
    }
}

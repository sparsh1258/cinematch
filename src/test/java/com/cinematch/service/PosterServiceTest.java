package com.cinematch.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PosterServiceTest {

    @Test
    void escapesXml() {
        assertThat(PosterService.escape("<Tom & Jerry>")).isEqualTo("&lt;Tom &amp; Jerry&gt;");
    }

    @Test
    void wrapsLongTitles() {
        assertThat(PosterService.wrap("The Lord of the Rings", 15, 5)).containsExactly("The Lord of the", "Rings");
    }

    @Test
    void convertsHslToHex() {
        assertThat(PosterService.hslToHex(0, 1.0, 0.5)).isEqualTo("#ff0000");
        assertThat(PosterService.hslToHex(120, 1.0, 0.5)).isEqualTo("#00ff00");
        assertThat(PosterService.hslToHex(200, 0.55, 0.34)).matches("#[0-9a-f]{6}");
    }
}

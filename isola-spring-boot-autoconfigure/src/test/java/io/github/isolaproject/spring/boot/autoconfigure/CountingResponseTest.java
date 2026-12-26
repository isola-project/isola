// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.spring.boot.autoconfigure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import jakarta.servlet.ServletOutputStream;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

class CountingResponseTest {

    @Test
    void countsBytesWrittenToTheStreamAndPassesThemThrough() throws IOException {
        MockHttpServletResponse target = new MockHttpServletResponse();
        CountingResponse response = new CountingResponse(target);

        ServletOutputStream out = response.getOutputStream();
        out.write('a');
        out.write("bcdef".getBytes(StandardCharsets.US_ASCII), 1, 3);
        out.write(ByteBuffer.wrap("xyz".getBytes(StandardCharsets.US_ASCII)));
        out.flush();

        assertEquals(7, response.count());
        assertEquals("acdexyz", target.getContentAsString());
        assertSame(out, response.getOutputStream());
    }

    @Test
    void countsCharactersWrittenToTheWriter() throws IOException {
        MockHttpServletResponse target = new MockHttpServletResponse();
        CountingResponse response = new CountingResponse(target);

        PrintWriter writer = response.getWriter();
        writer.print("hello");
        writer.write('!');
        writer.write("--ab--", 2, 2);
        writer.flush();

        assertEquals(8, response.count());
        assertEquals("hello!ab", target.getContentAsString());
        assertSame(writer, response.getWriter());
    }

    @Test
    void startsAtZero() {
        assertEquals(0, new CountingResponse(new MockHttpServletResponse()).count());
    }
}

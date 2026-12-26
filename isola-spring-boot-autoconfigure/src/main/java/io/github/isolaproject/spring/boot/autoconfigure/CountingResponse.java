// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.spring.boot.autoconfigure;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.Writer;
import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Counts what the application writes to a response, without buffering it. Bytes written to the
 * output stream are counted exactly; characters written to the writer are counted as characters,
 * which approximates the byte size closely enough for a volume feature.
 */
final class CountingResponse extends HttpServletResponseWrapper {

    private final AtomicLong count = new AtomicLong();
    private ServletOutputStream outputStream;
    private PrintWriter writer;

    CountingResponse(HttpServletResponse response) {
        super(response);
    }

    /**
     * What the application has written so far.
     *
     * @return bytes written to the stream plus characters written to the writer
     */
    long count() {
        return count.get();
    }

    @Override
    public synchronized ServletOutputStream getOutputStream() throws IOException {
        if (outputStream == null) {
            outputStream = new CountingOutputStream(super.getOutputStream(), count);
        }
        return outputStream;
    }

    @Override
    public synchronized PrintWriter getWriter() throws IOException {
        if (writer == null) {
            writer = new PrintWriter(new CountingWriter(super.getWriter(), count));
        }
        return writer;
    }

    private static final class CountingOutputStream extends ServletOutputStream {

        private final ServletOutputStream delegate;
        private final AtomicLong count;

        CountingOutputStream(ServletOutputStream delegate, AtomicLong count) {
            this.delegate = delegate;
            this.count = count;
        }

        @Override
        public void write(int b) throws IOException {
            delegate.write(b);
            count.incrementAndGet();
        }

        @Override
        public void write(byte[] b, int off, int len) throws IOException {
            delegate.write(b, off, len);
            count.addAndGet(len);
        }

        @Override
        public void write(ByteBuffer buffer) throws IOException {
            int remaining = buffer.remaining();
            delegate.write(buffer);
            count.addAndGet(remaining - buffer.remaining());
        }

        @Override
        public void flush() throws IOException {
            delegate.flush();
        }

        @Override
        public void close() throws IOException {
            delegate.close();
        }

        @Override
        public boolean isReady() {
            return delegate.isReady();
        }

        @Override
        public void setWriteListener(WriteListener listener) {
            delegate.setWriteListener(listener);
        }
    }

    private static final class CountingWriter extends Writer {

        private final Writer delegate;
        private final AtomicLong count;

        CountingWriter(Writer delegate, AtomicLong count) {
            this.delegate = delegate;
            this.count = count;
        }

        @Override
        public void write(char[] buffer, int off, int len) throws IOException {
            delegate.write(buffer, off, len);
            count.addAndGet(len);
        }

        @Override
        public void write(int c) throws IOException {
            delegate.write(c);
            count.incrementAndGet();
        }

        @Override
        public void write(String text, int off, int len) throws IOException {
            delegate.write(text, off, len);
            count.addAndGet(len);
        }

        @Override
        public void flush() throws IOException {
            delegate.flush();
        }

        @Override
        public void close() throws IOException {
            delegate.close();
        }
    }
}

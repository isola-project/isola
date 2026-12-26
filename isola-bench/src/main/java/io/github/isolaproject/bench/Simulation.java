// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 The Isola Authors
package io.github.isolaproject.bench;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;

/**
 * Replays sessions in simulated time: all calls of all sessions, interleaved in time order (ties
 * broken by session ID), one at a time. Sequential replay keeps runs deterministic.
 */
public final class Simulation {

    private Simulation() {
    }

    /**
     * Runs every session through a transport.
     *
     * @param sessions  the sessions
     * @param transport where calls go
     * @return one outcome per session, in the order given
     */
    public static List<SessionOutcome> run(List<Session> sessions, Transport transport) {
        int[] firstFlag = new int[sessions.size()];
        String[] firstReason = new String[sessions.size()];
        int[] flaggedCalls = new int[sessions.size()];
        Arrays.fill(firstFlag, -1);

        PriorityQueue<Cursor> queue = new PriorityQueue<>(Comparator
                .comparing((Cursor cursor) -> cursor.session().calls().get(cursor.next()).at())
                .thenComparingInt(cursor -> cursor.session().id()));
        for (int i = 0; i < sessions.size(); i++) {
            queue.add(new Cursor(i, sessions.get(i), 0));
        }
        while (!queue.isEmpty()) {
            Cursor cursor = queue.poll();
            TimedCall call = cursor.session().calls().get(cursor.next());
            CallResult result = transport.send(cursor.session(), call.at(), call.call());
            if (result.flagged()) {
                flaggedCalls[cursor.index()]++;
                if (firstFlag[cursor.index()] < 0) {
                    firstFlag[cursor.index()] = cursor.next();
                    firstReason[cursor.index()] = result.reason();
                }
            }
            if (cursor.next() + 1 < cursor.session().calls().size()) {
                queue.add(new Cursor(cursor.index(), cursor.session(), cursor.next() + 1));
            }
        }

        List<SessionOutcome> outcomes = new ArrayList<>(sessions.size());
        for (int i = 0; i < sessions.size(); i++) {
            outcomes.add(new SessionOutcome(sessions.get(i), firstFlag[i], firstReason[i], flaggedCalls[i]));
        }
        return outcomes;
    }

    private record Cursor(int index, Session session, int next) {
    }
}

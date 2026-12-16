/*
 * This file is part of VEY Wallet.
 *
 * Copyright (C) 2026 The Veylorah Project
 *
 * VEY Wallet is free software: you can redistribute it and/or modify it
 * under the terms of the GNU Affero General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at
 * your option) any later version.
 *
 * VEY Wallet is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE. See the GNU Affero General Public
 * License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with VEY Wallet. If not, see <http://www.gnu.org/licenses/>.
 */

package org.veylorah.wallet;

import java.util.Objects;

/** Minimal test support: the build has no test library, tests are plain programs that exit non-zero on failure. */
final class Checks {

    private static int passed;

    private Checks() {
    }

    /** Thrown by a failed test so that the caller's cleanup (stopping processes) still runs. */
    static final class Failed extends RuntimeException {
        Failed(String name) {
            super("test failed: " + name);
        }
    }

    /** Runs a test program and ends the JVM with its result. */
    static void main(Step program) {
        int code = 0;
        try {
            program.run();
            System.out.println("RESULT: PASS (" + passed + " tests)");
        } catch (Throwable t) {
            if (!(t instanceof Failed)) t.printStackTrace(System.out);
            System.out.println("RESULT: FAIL");
            code = 1;
        }
        System.out.flush();
        System.exit(code);
    }

    interface Step {
        void run() throws Exception;
    }

    static void test(String name, Step step) {
        try {
            step.run();
            passed++;
            System.out.println("  ok    " + name);
        } catch (Throwable t) {
            System.out.println("  FAIL  " + name + ": " + t);
            t.printStackTrace(System.out);
            throw new Failed(name);
        }
    }

    static void equal(Object expected, Object actual) {
        if (!Objects.equals(expected, actual)) throw new AssertionError("expected <" + expected + "> but was <" + actual + ">");
    }

    static void isTrue(boolean condition, String what) {
        if (!condition) throw new AssertionError(what);
    }

    static void fails(Class<? extends Throwable> type, Step step) {
        try {
            step.run();
        } catch (Throwable t) {
            if (type.isInstance(t)) return;
            throw new AssertionError("expected " + type.getSimpleName() + " but got " + t);
        }
        throw new AssertionError("expected " + type.getSimpleName());
    }
}

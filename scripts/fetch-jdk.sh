#!/bin/sh
# Prints how to get the JDK the build needs: BellSoft Liberica JDK 21 "Full" (includes JavaFX).
# CI uses actions/setup-java with distribution "liberica", java-package "jdk+fx".
echo "Install BellSoft Liberica JDK 21 Full (jdk+fx) from https://bell-sw.com/pages/downloads/ and set JAVA_HOME."

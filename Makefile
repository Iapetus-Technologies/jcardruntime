# Modified by JCardRuntime contributors in 2026.
export TZ := UTC
export LC_ALL := C.UTF-8
SHELL := /bin/bash
# The normal build uses JAVA_HOME or the JDK on PATH. Override JAVA17/21/25 for a specific job.
JAVA17 ?= $(JAVA_HOME)
JAVA21 ?= $(JAVA_HOME)
JAVA25 ?= $(JAVA_HOME)

.PHONY: reference verify 17 21 25 test fast fastinstall jcardsim-compat reuse ci gate format format-check
verify:
	./mvnw -B clean verify

# Fail visibly if a versioned target would run the wrong JVM.
17 21 25:
	@home="$(JAVA$@)"; exe="$${home:+$$home/bin/}java"; \
	"$$exe" -XshowSettings:properties -version 2>&1 | grep -Eq 'java[.]specification[.]version = $@$$' || \
	    { echo "Set JAVA$@ or JAVA_HOME to a JDK $@ installation" >&2; exit 1; }
	JAVA_HOME="$(JAVA$@)" ./mvnw -B clean $(if $(filter 17,$@),install,verify)

reference:
	JAVA_HOME="$(JAVA17)" bash scripts/cache-jcdk.sh
	JAVA_HOME="$(JAVA17)" ./mvnw -B clean install
	python3 scripts/reference/inventory.py
	JAVA17_HOME="$(JAVA17)" JAVA25_HOME="$(JAVA25)" JC_TOOLS_ZIP="$(HOME)/.m2/repository/vnd/oracle/javacard-sdk/26.1/javacard-sdk-26.1.zip" python3 scripts/reference/verify.py

ci: export CI=true
ci: 25

test:
	./mvnw clean verify

fast:
	JAVA_HOME="$(JAVA17)" ./mvnw -DskipTests -Dspotbugs.skip=true clean package

fastinstall:
	./mvnw -DskipTests -Djacoco.skip=true -Dspotbugs.skip=true -Dcaps.skip=true clean install

# Build and exercise both SELECT signatures without changing the standard artifact.
jcardsim-compat:
	JAVA_HOME="$(JAVA17)" ./mvnw -B -pl tool -am package
	"$(if $(JAVA17),$(JAVA17)/bin/)java" -cp tool/target/jcardruntime.jar scripts/JCardSimCompat.java
	JAVA_HOME="$(JAVA17)" bash scripts/verify-jcardsim-compat.sh

reuse:
	reuse --no-multiprocessing lint
	python3 scripts/check-licenses.py --source

# Everything a commit must pass before it is ready: REUSE, then the full check build as CI runs it
gate: reuse ci

format:
	./mvnw -q spotless:apply

format-check:
	./mvnw -q spotless:check

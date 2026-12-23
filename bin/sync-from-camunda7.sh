#!/usr/bin/env bash
#
# Makes the code of this repository again from a commit of the Camunda 7 adapter, and commits
# the result to the branch 'generated'.
#
# The branch 'generated' holds nothing but what this script writes. 'main' merges it, so a
# Camunda 7 change reaches 'main' as an ordinary merge. Conflicts appear only where 'main' has
# its own fixes on top. CONTRIBUTING.md, section "Following the Camunda 7 adapter", says what to
# do before and after the merge.
#
# What the script does, in this order:
#
#   1. It clones the Camunda 7 adapter and checks out the given commit.
#   2. It copies that tree into a worktree of 'generated'. The files in KEPT_BY_MAIN stay out,
#      because 'main' writes its own. The recipe file and the script which lists the type
#      renames come from the checkout this script runs in, not from Camunda 7.
#   3. It runs Operaton's OpenRewrite recipe. That one renames what belongs to the engine:
#      packages, Maven coordinates, the getters of the model API.
#   4. It lists the type renames and runs VanillaBP's recipe rewrite/vanillabp-operaton.yml.
#      That one renames what belongs to VanillaBP: the Java package, the classes, the adapter
#      type, the names in strings. Then it sets the Operaton version and the version of
#      java-uuid-generator in the root POM to the ones of the checkout it runs in.
#   5. It formats the result with the Spotless rules of the repository.
#   6. It commits the result as "generated from C7 <full sha>". It does not push.
#
# Usage:
#   bin/sync-from-camunda7.sh <camunda7 commit or tag>
#
# Environment:
#   C7_REPOSITORY   where the Camunda 7 adapter is cloned from (default: vanillabp/camunda7-adapter).
#                   A path to a local clone works too.
#   COMMIT_TRAILER  a last paragraph for the commit message, for instance a Co-Authored-By
#                   line (default: none)
#   MAVEN_ARGS      Maven reads this itself, in every call. For instance
#                   '-Dmaven.repo.local=/tmp/m2' keeps the run out of your local repository.
#
# The two recipes take about ten minutes together. On an error the script stops and leaves
# its working directory behind, so the error can be read there. It prints where that is.

set -euo pipefail

# The versions of the plugin running the recipes and of Operaton's recipe. Raise them when
# Maven Central has newer ones, in a commit of their own, and run the script again.
REWRITE_PLUGIN=org.openrewrite.maven:rewrite-maven-plugin:6.46.1
OPERATON_RECIPE=org.operaton:migrate-camunda-recipe:1.0.1

# Files of the Camunda 7 adapter which this repository writes itself. They are not copied, so
# 'generated' never holds them and a merge never touches them. The inventory of the client
# settings is one of them: it lists the settings of this engine, which has some Camunda 7 does
# not have.
KEPT_BY_MAIN=(
  .git
  .github
  AGENTS.md
  CLAUDE.md
  CONTRIBUTING.md
  DECISIONS.md
  # the fork writes its own pending decisions; a file of Camunda 7 with the same name would
  # clash with it on every sync, and Camunda 7's decisions hold here through decision 1 anyway
  DECISIONS.pending
  README.md
  UPGRADE.md
  client-configuration-inventory.yml
  renovate.json
  # The weekly load run of the Camunda 7 adapter measures that adapter against its own last
  # release. Its workflow is under .github and stays there, so these files would arrive here
  # half renamed and without anything that runs them.
  bin/load-run.sh
  load-test
)

# What a recipe run must not do. The build of a recipe run is not the build of the adapter:
# Spotless would complain about the POMs the recipe just changed, and the code does not
# compile until the fixes of 'main' are on top.
NO_BUILD=(
  -Dspotless.check.skip=true
  -Dmaven.main.skip=true
  -Dmaven.test.skip=true
  -Djacoco.skip=true
  -Dmaven.javadoc.skip=true
  -Dmaven.source.skip=true
)

if [ "$#" -ne 1 ]; then
  echo "Usage: $0 <camunda7 commit or tag>" >&2
  exit 2
fi
c7_ref=$1

# CDPATH is cleared because cd prints the directory it found through CDPATH.
repository=$(CDPATH= cd -- "$(dirname "$0")/.." && pwd)
c7_repository=${C7_REPOSITORY:-https://github.com/vanillabp/camunda7-adapter.git}

work=$(mktemp -d)
echo "Working in $work"

# 1. The Camunda 7 adapter at the given commit.
git clone --quiet "$c7_repository" "$work/c7"
git -C "$work/c7" checkout --quiet "$c7_ref"
c7_sha=$(git -C "$work/c7" rev-parse HEAD)
echo "Camunda 7 adapter at $c7_sha"

# 2. A worktree of 'generated', emptied and filled with the Camunda 7 tree. The branch is
# created without history where it does not exist yet.
tree="$work/generated"
if git -C "$repository" rev-parse --verify --quiet refs/heads/generated >/dev/null; then
  git -C "$repository" worktree add --quiet "$tree" generated
elif git -C "$repository" rev-parse --verify --quiet refs/remotes/origin/generated >/dev/null; then
  git -C "$repository" worktree add --quiet -b generated "$tree" origin/generated
else
  git -C "$repository" worktree add --quiet --orphan -b generated "$tree"
fi
find "$tree" -mindepth 1 -maxdepth 1 ! -name .git -exec rm -rf {} +
excludes=()
for kept in "${KEPT_BY_MAIN[@]}"; do
  excludes+=(--exclude "/$kept")
done
rsync -a "${excludes[@]}" "$work/c7/" "$tree/"
# The recipe works on a copy outside the tree. Its text rules would otherwise rename the
# words they look for in their own file.
recipe="$work/vanillabp-operaton.yml"
cp "$repository/rewrite/vanillabp-operaton.yml" "$recipe"

cd "$tree"

# 3. Operaton's recipe.
mvn --batch-mode --no-transfer-progress "${NO_BUILD[@]}" \
  "$REWRITE_PLUGIN:run" \
  -Drewrite.recipeArtifactCoordinates="$OPERATON_RECIPE" \
  -Drewrite.activeRecipes=org.operaton.rewrite.MigrateFromCamunda \
  -Drewrite.exportDatatables=false

# 4. VanillaBP's recipe.
"$repository/bin/write-type-renames.sh" "$tree" "$recipe"
mvn --batch-mode --no-transfer-progress "${NO_BUILD[@]}" \
  "$REWRITE_PLUGIN:run" \
  -Drewrite.configLocation="$recipe" \
  -Drewrite.activeRecipes=io.vanillabp.operaton.FromCamunda7 \
  -Drewrite.exportDatatables=false

# The recipe adds the Jackson pin to the core POM only where it finds the end of the
# dependencyManagement. Without the pin in 'generated', the next merge would quietly remove it
# from main.
# Exactly one entry: the marker counts what the rule wrote (none = it missed its place, two = it
# hit twice), and the second count catches a Jackson BOM which the Camunda 7 adapter brings itself.
if [ "$(grep -c 'Only the Operaton adapter has this entry' "$tree/core/pom.xml")" != 1 ] \
    || [ "$(grep -c '<artifactId>jackson-bom</artifactId>' "$tree/core/pom.xml")" != 1 ]; then
  echo "$tree/core/pom.xml does not hold exactly one Jackson pin of the rule JacksonOfTheFeelEngine. Check the rule's place, and whether the Camunda 7 adapter now brings a Jackson BOM itself." >&2
  exit 1
fi

# The Operaton version is the one of main. Renovate raises it there.
# Taking it from main means a sync never sets it back, and nobody raises it in a second place.
operaton_version=$(sed -n 's|.*<operaton\.version>\([^<]*\)</operaton\.version>.*|\1|p' "$repository/pom.xml" | head -n 1)
if [ -z "$operaton_version" ]; then
  echo "The root POM of $repository names no operaton.version, so the sync cannot know the version." >&2
  exit 1
fi
if ! grep -q '<operaton\.version>' "$tree/pom.xml"; then
  echo "The recipes left no operaton.version in the root POM of $tree, so the version cannot be set." >&2
  exit 1
fi
sed -i "s|<operaton\.version>[^<]*</operaton\.version>|<operaton.version>${operaton_version}</operaton.version>|" "$tree/pom.xml"

# java-uuid-generator is the version operaton-engine is built against, and that is not the one
# of the Camunda 7 adapter. It is taken from main for the same reason as the Operaton version.
uuid_version=$(sed -n 's|.*<java-uuid-generator\.version>\([^<]*\)</java-uuid-generator\.version>.*|\1|p' "$repository/pom.xml" | head -n 1)
if [ -z "$uuid_version" ]; then
  echo "The root POM of $repository names no java-uuid-generator.version, so the sync cannot know the version." >&2
  exit 1
fi
if ! grep -q '<java-uuid-generator\.version>' "$tree/pom.xml"; then
  echo "The recipes left no java-uuid-generator.version in the root POM of $tree, so the version cannot be set." >&2
  exit 1
fi
sed -i "s|<java-uuid-generator\.version>[^<]*</java-uuid-generator\.version>|<java-uuid-generator.version>${uuid_version}</java-uuid-generator.version>|" "$tree/pom.xml"

# The formatting rules of the repository, applied once here, so that 'main' never has to
# carry a formatting change of generated code. The recipes write correct code, but not always
# in the layout Spotless checks.
mvn --batch-mode --no-transfer-progress com.diffplug.spotless:spotless-maven-plugin:apply

# The recipe and the script which wrote its type renames go into the commit as they were
# used, so 'generated' shows how it was made.
mkdir -p "$tree/rewrite" "$tree/bin"
cp "$recipe" "$tree/rewrite/vanillabp-operaton.yml"
cp "$repository/bin/write-type-renames.sh" "$tree/bin/"

# 6. The commit, without the build output of the recipe runs. git keeps no empty
# directories, so the old package directories the type renames emptied disappear here.
find "$tree" -name target -type d -prune -exec rm -rf {} +
git add --all .
if git diff --cached --quiet && git rev-parse --verify --quiet HEAD >/dev/null; then
  # the same Camunda 7 commit with the same recipes gives the same tree
  echo "Nothing changed: 'generated' already holds what $c7_sha gives."
else
  git commit --quiet -m "generated from C7 $c7_sha" ${COMMIT_TRAILER:+-m "$COMMIT_TRAILER"}
  echo "Committed $(git rev-parse HEAD) to 'generated'. Push it, then merge it into main."
fi
cd "$repository"
git worktree remove --force "$tree"
rm -rf "$work"

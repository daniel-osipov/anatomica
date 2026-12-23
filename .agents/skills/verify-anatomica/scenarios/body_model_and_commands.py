import re
import zipfile

from playtest import scenario

INTERNAL = "neoforge/src/main/java/io/github/danielosipov/anatomica/internal"


@scenario("body-model-and-commands", covers=["core/src/main", "api/src/main", INTERNAL, "neoforge/src/main/resources"], needs=["client"],
          source="docs/SPEC.md")
def others_see_a_missing_arm(t):
    """When a player loses an arm, other players see it gone. A reset brings it back."""
    slim, wide = t.client("Slim"), t.client("Wide")
    t.rcon("tp Slim 8.5 -60 8.5 0 0", "tp Wide 8.5 -60 11.3")
    wide.aim(8.5, -59, 8.5)
    t.step("Slim loses the left arm", at="Slim")
    t.rcon("anatomica set left_arm missing Slim")
    t.expect("left_arm=missing", "anatomica inspect Slim")
    t.sleep(1.5)  # until the other client shows it
    wide.shot("arm_missing", "another player from the front; the arm on the right side of the picture is gone, the other arm and both legs are there")
    t.step("Reset", at="Slim")
    t.rcon("anatomica reset Slim")
    t.expect("Unmodified: true", "anatomica inspect Slim")
    t.sleep(1.5)  # until the other client shows it
    wide.shot("arm_back", "the same player from the front with both arms")


@scenario("api-boundary-and-packaging", covers=["neoforge/src/main/templates", "neoforge/src/main/resources/META-INF", "neoforge/build.gradle"], needs=[],
          source="README.md; features/api-boundary-and-packaging.md")
def one_jar_is_enough(t):
    """The mod's jar holds core, api and data, says which version it is, and nothing of the example mod."""
    t.sh(*t.mod.build)
    with zipfile.ZipFile(t.mod.jar) as jar:
        names, about = jar.namelist(), jar.read("META-INF/neoforge.mods.toml").decode()
    package = "io/github/danielosipov/anatomica"
    for part in (f"{package}/core/", f"{package}/api/", f"{package}/internal/", "data/anatomica/anatomica/deficit/", "META-INF/accesstransformer.cfg", "LICENSE",
                 "COPYING.LESSER", "NOTICE"):
        t.check(f"has {part}", any(part in name for name in names), t.mod.jar)
    version = re.search(r"^mod_version=(.+)$", (t.repo / "gradle.properties").read_text(), re.M)[1]
    t.check("names its version", f'version="{version}"' in about and "${" not in about, about)
    foreign = [name for name in names if "anatomica/example" in name or "anatomica_example" in name or "spike" in name.lower()]
    t.check("nothing foreign", not foreign, foreign)

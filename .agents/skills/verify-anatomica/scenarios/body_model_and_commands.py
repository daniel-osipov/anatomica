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

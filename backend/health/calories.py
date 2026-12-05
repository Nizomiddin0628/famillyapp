"""Calories and walking distance: estimates from a person's weight and height.

Plain arithmetic, no database: health.services gives it the numbers. Where a parent has not typed
a child's weight or height (or an adult their own), the usual ones for the age are used and the
answer says so (known = False), so the app can ask for the real ones.

The estimates (gross, as fitness apps show them):
- walking: about 0.5 kcal per kg per km; the distance is the day's steps (the run's steps taken
  out) times the stride, 0.414 x height, or the GPS walks of the day if they came to more;
- running: about 1 kcal per kg per km;
- exercises: MET x kg x hours of the set (a counted set without its time: 3 s a time).
"""

from dataclasses import dataclass

WALK_KCAL_PER_KG_KM = 0.5
RUN_KCAL_PER_KG_KM = 1.0
STRIDE_PER_HEIGHT = 0.414
SECONDS_PER_REP = 3

# Metabolic equivalents of the exercises (Compendium of Physical Activities, calisthenics).
MET = {
    "pushup": 3.8,
    "squat": 5.0,
    "jumping_jack": 8.0,
    "pullup": 8.0,
    "plank": 3.8,
    "lunge": 3.8,
    "high_knees": 8.0,  # running on the spot
    "situp": 3.8,
    "glute_bridge": 2.8,
    "toe_touch": 2.8,
    "wall_sit": 2.8,
    "jump_rope": 8.8,  # slow pace
    "one_leg": 2.3,  # balance training
}

# The usual weight (kg) and height (cm) of a child of an age, boys and girls together (WHO growth
# references, rounded); past the table an adult's.
CHILD_WEIGHT_KG = {2: 12, 3: 14, 4: 16, 5: 18, 6: 20, 7: 23, 8: 25, 9: 28, 10: 32, 11: 36, 12: 40, 13: 45, 14: 50, 15: 55, 16: 58, 17: 60}
CHILD_HEIGHT_CM = {2: 87, 3: 96, 4: 103, 5: 110, 6: 116, 7: 122, 8: 128, 9: 133, 10: 138, 11: 143, 12: 149, 13: 156, 14: 163, 15: 167, 16: 169, 17: 170}
ADULT_WEIGHT_KG = 70
ADULT_HEIGHT_CM = 170


@dataclass(frozen=True)
class Body:
    weight_kg: int
    height_cm: int
    # Both typed in by the family; else (one or both) the usual ones for the age.
    known: bool

    @property
    def stride_m(self) -> float:
        return STRIDE_PER_HEIGHT * self.height_cm / 100


def body(weight_kg: int | None, height_cm: int | None, age: int | None) -> Body:
    """The person's body for the estimates. [age] None = an adult."""
    if age is None or age >= 18:
        usual_weight, usual_height = ADULT_WEIGHT_KG, ADULT_HEIGHT_CM
    else:
        key = min(max(age, 2), 17)
        usual_weight, usual_height = CHILD_WEIGHT_KG[key], CHILD_HEIGHT_CM[key]
    return Body(
        weight_kg=weight_kg or usual_weight,
        height_cm=height_cm or usual_height,
        known=bool(weight_kg and height_cm),
    )


def walk_m(steps: int, run_steps: int, person: Body) -> int:
    """Metres walked: the day's steps, less the steps of its runs (those are counted by GPS)."""
    return round(max(steps - run_steps, 0) * person.stride_m)


def walk_kcal(metres: int, person: Body) -> int:
    return round(WALK_KCAL_PER_KG_KM * person.weight_kg * metres / 1000)


def workout_kcal(kind: str, count: int, seconds: int, distance_m: int, person: Body) -> int:
    """A walk's, a run's or an exercise's calories."""
    if kind == "run":
        return round(RUN_KCAL_PER_KG_KM * person.weight_kg * distance_m / 1000)
    if kind == "walk":
        return walk_kcal(distance_m, person)
    met = MET.get(kind)
    if met is None:
        return 0
    active = seconds or count * SECONDS_PER_REP
    return round(met * person.weight_kg * active / 3600)

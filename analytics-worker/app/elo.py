"""Dynamic Elo rating calculation for Hito 1."""


def calculate_elo(
    rating_a: int,
    rating_b: int,
    a_won: bool,
    k_factor: int = 32,
) -> tuple[int, int]:
    """Return updated (rating_a, rating_b) using symmetric logistic Elo."""
    expected_a = 1.0 / (1.0 + 10.0 ** ((rating_b - rating_a) / 400.0))
    actual_a = 1.0 if a_won else 0.0
    delta = round(k_factor * (actual_a - expected_a))
    return rating_a + delta, rating_b - delta

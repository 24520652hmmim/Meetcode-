# BE-119 Elo algorithm

[EloCalculator](../../backend/user-service/src/main/java/com/meetcode/user/service/EloCalculator.java) uses `K = 32` and the standard logistic expectation with a 400-point scale. Win, draw and loss correspond to 1, 0.5 and 0. One rounded delta is transferred between players and bounded so both ratings remain in the 0–100,000 range accepted by matchmaking. New users start at 1200. At equal ratings a decisive result moves 16 points from loser to winner.

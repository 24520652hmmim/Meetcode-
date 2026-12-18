# BE-125 User ranking API

`GET /api/v1/users/me/ranking` takes identity from the bearer JWT. It returns `ranked=true`, current one-based rank and rating for an active user with a rated battle. With no qualifying history, it returns `ranked=false`. The endpoint reads authoritative PostgreSQL state. It can show a newly committed rank before the global Redis page updates.

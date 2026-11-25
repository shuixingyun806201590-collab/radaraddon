# while #on = 1: the player is carried 2 m a tick (40 m/s) east for 10 s, then west for 10 s, at y 700 (start it with /function bench:start)
execute if score #on bench matches 1 run scoreboard players add #t bench 1
execute if score #on bench matches 1 if score #t bench matches 1..200 as @a at @s run tp @s ~2 700 ~
execute if score #on bench matches 1 if score #t bench matches 201..400 as @a at @s run tp @s ~-2 700 ~
execute if score #t bench matches 400.. run scoreboard players set #t bench 0

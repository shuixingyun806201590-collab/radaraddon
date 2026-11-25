# while #on = 1: carry the player 3 m/tick (60 m/s) along x between 1300 and 4300 at y 700, z -600 (monitor at x 2800 in the middle)
execute if score #on bench matches 1 store result score #x bench run data get entity @p Pos[0]
execute if score #on bench matches 1 if score #x bench matches 4300.. run scoreboard players set #dir bench -1
execute if score #on bench matches 1 if score #x bench matches ..1300 run scoreboard players set #dir bench 1
execute if score #on bench matches 1 if score #dir bench matches 1 as @p at @s run tp @s ~3 700 -600
execute if score #on bench matches 1 if score #dir bench matches -1 as @p at @s run tp @s ~-3 700 -600
# once a second: is the monitor's block loaded, and where is the player
scoreboard players add #s bench 1
execute if score #s bench matches 20.. run function bench:probe

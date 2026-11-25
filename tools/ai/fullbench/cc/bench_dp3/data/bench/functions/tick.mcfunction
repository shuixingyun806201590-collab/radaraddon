# #mode 1 (segment ii, generated): 3 m/tick (60 m/s) along x 1300 <-> 4300 at y 700, z -600 (CC monitor at x 2800)
# #mode 2 (segment i, never generated): 3 m/tick east along z -6000 from x 1300, one way
execute if score #on bench matches 1 store result score #x bench run data get entity @p Pos[0]
execute if score #on bench matches 1 if score #mode bench matches 1 if score #x bench matches 4300.. run scoreboard players set #dir bench -1
execute if score #on bench matches 1 if score #mode bench matches 1 if score #x bench matches ..1300 run scoreboard players set #dir bench 1
execute if score #on bench matches 1 if score #mode bench matches 1 if score #dir bench matches 1 as @p at @s run tp @s ~3 700 -600
execute if score #on bench matches 1 if score #mode bench matches 1 if score #dir bench matches -1 as @p at @s run tp @s ~-3 700 -600
execute if score #on bench matches 1 if score #mode bench matches 2 as @p at @s run tp @s ~3 700 -6000
scoreboard players add #s bench 1
execute if score #s bench matches 20.. run function bench:probe

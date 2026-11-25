scoreboard players set #s bench 0
scoreboard players set #ml bench 0
execute if loaded 2802 100 -600 run scoreboard players set #ml bench 1
tellraw @a [{"text":"MPROBE x="},{"score":{"name":"#x","objective":"bench"}},{"text":" loaded="},{"score":{"name":"#ml","objective":"bench"}}]

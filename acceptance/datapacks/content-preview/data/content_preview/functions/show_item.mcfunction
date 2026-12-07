# Replace only this fixture's previous display before placing the next item.
kill @e[type=minecraft:item_display,tag=content_preview.item]
$summon minecraft:item_display ~ ~ ~ {Tags:["content_preview.item"],item:{id:"$(asset)",Count:1b},brightness:{sky:15,block:15}}

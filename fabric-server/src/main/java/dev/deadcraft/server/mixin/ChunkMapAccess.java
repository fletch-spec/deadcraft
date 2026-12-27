package dev.deadcraft.server.mixin;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.server.level.ChunkMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** What the server sends to whom. */
@Mixin(ChunkMap.class)
public interface ChunkMapAccess {
	@Accessor("entityMap")
	Int2ObjectMap<?> deadcraft$entities();
}

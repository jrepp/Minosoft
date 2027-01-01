/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.reference;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.network.ConfigurationTask;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.extensions.IServerConfigurationPacketListenerExtension;
import net.neoforged.neoforge.network.configuration.ICustomConfigurationTask;
import net.neoforged.neoforge.network.event.OnGameConfigurationEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlerEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/** Optional configuration transport; captures the live recipe manager on its server thread. */
final class ReferenceSnapshotSync {
    private final ResourceLocation CHUNK;
    private final ResourceLocation ACK;
    private final ConfigurationTask.Type TASK;
    private final Capture capture;
    @FunctionalInterface interface Capture { byte[][] get() throws IOException; }
    private static final int CHUNK_BYTES=32*1024;
    private final Map<Connection,byte[]> pending=Collections.synchronizedMap(new WeakHashMap<>());

    ReferenceSnapshotSync(String channel,Capture capture) {
        CHUNK=new ResourceLocation("minosoft_reference",channel);ACK=new ResourceLocation("minosoft_reference",channel+"_ack");TASK=new ConfigurationTask.Type(CHUNK.toString());this.capture=capture;
    }

    void register(IEventBus bus) {
        bus.addListener(this::payloads);
        bus.addListener(EventPriority.LOWEST,this::configure);
    }

    private void payloads(RegisterPayloadHandlerEvent event) {
        var registrar=event.registrar("minosoft_reference").versioned("1").optional();
        registrar.configuration(CHUNK,buffer -> Payload.read(CHUNK,buffer,false),handlers -> handlers.client((payload,context) -> {
            throw new IllegalStateException("The reference exporter is a server-side helper");
        }));
        registrar.configuration(ACK,buffer -> Payload.read(ACK,buffer,true),handlers -> handlers.server((payload,context) -> {
            Connection connection=context.channelHandlerContext().pipeline().get(Connection.class);
            byte[] expected=pending.remove(connection);
            if (expected==null || !MessageDigest.isEqual(expected,payload.bytes)) throw new IllegalArgumentException("Unexpected recipe declaration acknowledgement");
            context.taskCompletedHandler().onTaskCompleted(TASK);
        }));
    }

    private void configure(OnGameConfigurationEvent event) {
        var listener=(IServerConfigurationPacketListenerExtension)event.getListener();
        if (!listener.isConnected(CHUNK) || !listener.isConnected(ACK)) return;
        event.register(new ICustomConfigurationTask() {
            @Override public Type type() { return TASK; }
            @Override public void run(Consumer<CustomPacketPayload> sender) {
                var server=ServerLifecycleHooks.getCurrentServer();
                if (server==null) throw new IllegalStateException("No server owns recipe declarations");
                server.execute(() -> {
                    try {
                        if (!listener.getConnection().isConnected()) return;
                        byte[][] snapshot=capture.get();
                        if(snapshot.length!=2 || snapshot[0].length<1 || snapshot[0].length>32*1024*1024 || snapshot[1].length<1 || snapshot[1].length>10*1024*1024)throw new IOException("Invalid snapshot budgets");
                        UUID nonce=UUID.randomUUID();
                        var hash=MessageDigest.getInstance("SHA-256");hash.update(snapshot[0]);hash.update(snapshot[1]);
                        byte[] digest=hash.digest();
                        byte[] expected=ByteBuffer.allocate(48).putLong(nonce.getMostSignificantBits()).putLong(nonce.getLeastSignificantBits()).put(digest).array();
                        if (pending.putIfAbsent(listener.getConnection(),expected)!=null) throw new IllegalStateException("Repeated declaration task");
                        int total=Math.addExact(snapshot[0].length,snapshot[1].length);
                        for (int offset=0;offset<total;offset+=CHUNK_BYTES) {
                            int length=Math.min(CHUNK_BYTES,total-offset);
                            var chunk=ByteBuffer.allocate(68+length).putInt(1).putLong(nonce.getMostSignificantBits()).putLong(nonce.getLeastSignificantBits())
                                .putInt(snapshot[0].length).putInt(snapshot[1].length).putInt(offset).put(digest).putInt(length);
                            for (int index=offset;index<offset+length;index++) {
                                chunk.put(index<snapshot[0].length ? snapshot[0][index] : snapshot[1][index-snapshot[0].length]);
                            }
                            sender.accept(new Payload(CHUNK,chunk.array()));
                        }
                    } catch (IOException | NoSuchAlgorithmException | RuntimeException error) {
                        pending.remove(listener.getConnection());
                        listener.disconnect(Component.literal("Cannot synchronize authoritative recipe declarations: "+error.getClass().getSimpleName()));
                    }
                });
            }
        });
    }

    private static final class Payload implements CustomPacketPayload {
        private final ResourceLocation id;
        private final byte[] bytes;
        private Payload(ResourceLocation id,byte[] bytes) { this.id=id;this.bytes=bytes; }
        @Override public ResourceLocation id() { return id; }
        @Override public void write(FriendlyByteBuf buffer) { buffer.writeBytes(bytes); }
        private static Payload read(ResourceLocation id,FriendlyByteBuf buffer,boolean acknowledgement) {
            int size=buffer.readableBytes();
            if (acknowledgement ? size!=48 : size<69 || size>68+CHUNK_BYTES) throw new IllegalArgumentException("Invalid recipe declaration payload size");
            byte[] bytes=new byte[size];buffer.readBytes(bytes);return new Payload(id,bytes);
        }
    }
}

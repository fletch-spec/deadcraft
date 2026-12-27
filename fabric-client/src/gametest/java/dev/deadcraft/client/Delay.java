package dev.deadcraft.client;

import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import java.util.ArrayDeque;
import java.util.Queue;
import java.util.Random;
import java.util.concurrent.TimeUnit;

/**
 * A made-up distance between this client and its server: everything takes {@code -Ddeadcraft.delay} ms each way, up to
 * {@code -Ddeadcraft.jitter} more at random, and now and then a tenth of a second on top. In order, as the internet does it.
 */
public final class Delay extends ChannelDuplexHandler {
	private static final long MS = Integer.getInteger("deadcraft.delay", 0), JITTER = Integer.getInteger("deadcraft.jitter", 0);
	private static final int HELD_UP_ONCE_IN = 500, HELD_UP_MS = 100;

	private final Random random = new Random();
	private long in, out;
	/** Each timer sends the first that's waiting, not its own: two due at once would otherwise change places. */
	private final Queue<Runnable> coming = new ArrayDeque<>(), going = new ArrayDeque<>();

	public static boolean on() {
		return MS > 0;
	}

	private long due(long last) {
		double ms = MS + JITTER * random.nextDouble() + (JITTER > 0 && random.nextInt(HELD_UP_ONCE_IN) == 0 ? HELD_UP_MS : 0);
		return Math.max(last, System.nanoTime() + (long) (ms * 1e6));
	}

	private static void at(ChannelHandlerContext ctx, long due, Queue<Runnable> line, Runnable what) {
		line.add(what);
		ctx.executor().schedule(() -> line.remove().run(), due - System.nanoTime(), TimeUnit.NANOSECONDS);
	}

	@Override
	public void channelRead(ChannelHandlerContext ctx, Object msg) {
		at(ctx, in = due(in), coming, () -> {
			ctx.fireChannelRead(msg);
			ctx.fireChannelReadComplete();
		});
	}

	@Override
	public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) {
		at(ctx, out = due(out), going, () -> ctx.writeAndFlush(msg, promise));
	}

	@Override
	public void close(ChannelHandlerContext ctx, ChannelPromise promise) {
		at(ctx, out = due(out), going, () -> ctx.close(promise));
	}
}

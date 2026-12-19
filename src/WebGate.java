package wordecho;
import io.netty.buffer.*;
import io.netty.channel.*;
import io.netty.handler.codec.ByteToMessageDecoder;
import io.netty.handler.codec.http.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Only examine the first bytes. Removal forwards the untouched buffer, including partial game frames. */
public final class WebGate extends ByteToMessageDecoder {
 private final WebServer service;
 private WebGate(WebServer service){this.service=service;}
 public static void install(Channel ch){
  var w=WordEcho.web;
  if(w!=null&&w.shared&&ch.localAddress() instanceof InetSocketAddress a&&a.getPort()==w.actualPort&&
     (w.bound.isAnyLocalAddress()||w.bound.equals(a.getAddress())))
   ch.pipeline().addAfter("timeout","wordecho_detect",new WebGate(w));
 }
 @Override protected void decode(ChannelHandlerContext ctx,ByteBuf input,List<Object> out){
  int n=input.readableBytes();if(n==0)return;
  var pipe=ctx.pipeline();
  String prefix=input.toString(input.readerIndex(),Math.min(n,8),StandardCharsets.US_ASCII);
  for(String method:List.of("GET /","POST /","PUT /","DELETE /")){
   if(n<method.length()&&method.startsWith(prefix))return;
   if(!prefix.startsWith(method))continue;
   pipe.addAfter(ctx.name(),"wm_http",new HttpServerCodec());
   pipe.addAfter("wm_http","wm_body",new HttpObjectAggregator(WebServer.LIMIT));
   pipe.addAfter("wm_body","wm_api",new SimpleChannelInboundHandler<FullHttpRequest>(){
    boolean handled;
    @Override protected void channelRead0(ChannelHandlerContext c,FullHttpRequest r){
     if(handled||!service.shared||!r.decoderResult().isSuccess()){c.close();return;}
     handled=true;c.channel().config().setAutoRead(false);
     var req=new WebServer.Request(r.method().name(),URI.create(r.uri()),r.headers().get("Cookie"),r.headers().get("X-WordEcho"),
      ((InetSocketAddress)c.channel().remoteAddress()).getAddress(),r.content().toString(StandardCharsets.UTF_8));
     service.pool.execute(()->{
      var reply=service.handle(req);
      var res=new DefaultFullHttpResponse(HttpVersion.HTTP_1_1,HttpResponseStatus.valueOf(reply.status()),Unpooled.wrappedBuffer(reply.bytes()));
      reply.headers().forEach((k,v)->res.headers().set(k,v));
      res.headers().set(HttpHeaderNames.CONNECTION,"close");HttpUtil.setContentLength(res,res.content().readableBytes());
      c.writeAndFlush(res).addListener(ChannelFutureListener.CLOSE);
     });
    }
    @Override public void exceptionCaught(ChannelHandlerContext c,Throwable t){c.close();}
   });
   break;
  }
  pipe.remove(this);
 }
}

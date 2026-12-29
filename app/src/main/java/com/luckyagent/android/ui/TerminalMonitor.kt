package com.luckyagent.android.ui

import com.luckyagent.android.data.openui.OpenUiDelta
import com.luckyagent.android.data.openui.OpenUiNode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

private val startedTerminal = Regex("""task_id=(shell-[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12})\nbackground terminal started""")

internal fun rejectedToolOutput(output: String): Boolean {
    val text = output.trim()
    return text.startsWith("Error:") ||
        text == "Tool not loaded in this request. Use capability_find and the appropriate loader first."
}

// Build a local OpenUI card from the real start receipt on both live and
// history paths. No generated HTML or log data enters the model transcript.
internal fun ChatBubble.terminalMonitor(allowCancel: Boolean = true): ChatBubble? {
    if (role != "tool" || toolName != "terminal" || !toolDone || toolSuccess == false || toolAttempt?.queued == true) return null
    val task = startedTerminal.matchEntire(toolOutput?.trim() ?: return null)?.groupValues?.get(1) ?: return null
    val args = runCatching { Json.parseToJsonElement(toolArgs.orEmpty()) as? JsonObject }.getOrNull()
    val background = args?.get("background") as? JsonPrimitive ?: return null
    if (background.content.lowercase() !in setOf("true", "1", "yes")) return null
    val treeId = "terminal-monitor-$task"
    val node = OpenUiNode(id = "output", type = "WebWidget", props = buildJsonObject {
        put("html", JsonPrimitive(terminalHtml.replace("__TASK_ID__", task)))
        put("allow_actions", JsonPrimitive(allowCancel))
        put("allow_external_images", JsonPrimitive(false))
    })
    return ChatBubble(
        id = treeId, role = "assistant", content = "",
        openUi = OpenUiDelta(treeId = treeId, state = "complete", nodes = listOf(node)),
    )
}

private const val terminalHtml = """
<!doctype html><html lang="zh-CN"><meta name="viewport" content="width=device-width, initial-scale=1">
<style>
:root{color-scheme:light dark;font:14px system-ui}body{margin:8px}
header,footer{display:flex;align-items:center;gap:8px;flex-wrap:wrap}
b{font-weight:600}small{opacity:.76;overflow-wrap:anywhere}
button{padding:10px 14px;border-radius:12px;font:inherit;background:#126553;color:white;border:0}
button:disabled{opacity:.52}#stop{color:#bd4831;background:transparent}
pre{padding:12px;background:#14202a;color:#d1eade;max-height:240px;overflow:auto;white-space:pre-wrap;overflow-wrap:anywhere;border-radius:12px;font:12px/1.5 monospace}
#note{font-size:12px;margin:6px 0;min-height:1.5em}
</style>
<header><b>后台终端</b><span id="state" role="status">尚未读取</span></header>
<small id="identifier"></small>
<pre id="log" hidden></pre>
<div id="note">按需读取日志，关闭卡片不会停止任务。</div>
<footer><button id="more">查看进度</button><button id="stop" hidden>取消任务</button></footer>
<script>
(function(){
 const id="__TASK_ID__", host=window.LuckyOpenUi;
 const el=x=>document.getElementById(x), log=el("log"), note=el("note"), more=el("more"), stop=el("stop"), state=el("state");
 el("identifier").textContent=id;
 let offset=0, busy=false;
 const saved=host&&host.restoreState&&host.restoreState();
 if(saved && saved.task===id && Number.isSafeInteger(saved.cursor) && saved.cursor>=0){
   offset=saved.cursor;
   more.textContent="继续查看";
   note.textContent="从第 "+offset+" 字节继续";
 }
 async function read(cancel){
   if(busy||document.hidden)return;
   if(!host||!host.invoke){note.textContent="当前客户端不支持读取终端";return}
   busy=true;
   more.disabled=stop.disabled=true;
   try{
     if(cancel) await host.invoke("terminalKill",{task_id:id});
     const p=await host.invoke("terminal.tasks.output",{task_id:id,offset:offset,limit:8192});
     if(!p||p.task_id!==id||!Number.isSafeInteger(p.offset)||p.offset<offset||
         !Number.isSafeInteger(p.next_offset)||p.next_offset<p.offset||typeof p.chunk!=="string")
       throw Error("响应不匹配，请重试");
     const running=p.state==="running", code=p.exit_code;
     const status=running?"运行中":p.state==="killed"?"已取消":p.state==="exited"&&Number.isInteger(code)?
       (code===0?"已完成":"失败"):"状态未确认";
     state.textContent=status+(Number.isInteger(code)?" · 退出码 "+code:"");
     const gap=p.offset>offset?"\n[早期日志已移除，跳过 "+(p.offset-offset)+" 字节]\n":"";
     log.textContent=(log.textContent+gap+p.chunk).slice(-24576);
     log.hidden=!log.textContent;
     log.scrollTop=log.scrollHeight;
     offset=p.next_offset;
     const hasMore=p.total_bytes>offset||(!Number.isSafeInteger(p.total_bytes)&&p.truncated);
     note.textContent="已读至 "+offset+" 字节"+(hasMore?" · 还有日志":running?" · 可手动刷新":" · 产物请以已核实的附件为准");
     more.textContent=hasMore?"继续读取":"刷新";
     more.hidden=!running&&!hasMore&&status!=="状态未确认";
     stop.hidden=!running||!host.canSendAction||!host.canSendAction();
     if(host.saveState)host.saveState({task:id,cursor:offset});
   }catch(error){
     state.textContent="状态未确认";
     note.textContent=(error&&error.message||"连接中断")+" · 保留读取位置";
     more.textContent="重试读取";
     more.hidden=false;
     stop.hidden=true;
   }finally{busy=false;more.disabled=stop.disabled=false}
 }
 more.onclick=()=>read(false);
 stop.onclick=()=>read(true);
})();
</script></html>
"""

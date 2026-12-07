
package com.wanweiju.browser;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * 0.137：多仓库连续长时间爬取（前台服务 + 通知告诉作者）。
 *
 * 输入一串地址（换行 / 逗号 / 空格分隔），逐个 RepoCrawl 真爬完整代码，
 * 每个完成后写一份平铺纯 TXT 到 files/shared，并发一条通知；
 * 全部跑完再发汇总通知（仓库信息 + 成功 / 跳过 / 失败计数）。
 *
 * 如实：前台服务在部分国产 ROM 上划掉后台仍可能被回收（0.101 就遇到过 5 秒超时），
 * 所以「长时间」指**不点返回、不划后台**时可持续跑；被系统回收会留下已完成的那几份 TXT，
 * 重新打开菜单再排一次剩下的即可，不谎称后台永不中断。
 */
public class RepoQueueService extends Service {
    public static final String CHANNEL = "wwj_repo_queue";
    public static final String EXTRA_URLS = "urls";
    public static final String EXTRA_LIMIT = "limitIdx";
    public static final String EXTRA_TOKEN = "token";
    public static final String ACTION_STOP = "wwj.repo.stop";
    private volatile boolean stop = false;
    private volatile int done = 0, total = 0;

    @Override public IBinder onBind(Intent i){ return null; }

    @Override public void onCreate(){
        super.onCreate();
        if(Build.VERSION.SDK_INT>=26){
            // 反射创建渠道：本发版用的 android.jar 较旧，编译期没有 NotificationChannel 类
            try{
                Class<?> cc=Class.forName("android.app.NotificationChannel");
                Object ch=cc.getConstructor(String.class,CharSequence.class,int.class)
                        .newInstance(CHANNEL,"GitHub 连续爬取",2);   // IMPORTANCE_LOW = 2
                NotificationManager nm=(NotificationManager)getSystemService(Context.NOTIFICATION_SERVICE);
                if(nm!=null) nm.getClass().getMethod("createNotificationChannel",cc).invoke(nm,ch);
            }catch(Throwable ignore){}
        }
    }

    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent!=null&&ACTION_STOP.equals(intent.getAction())){ stop=true; stopSelf(); return START_NOT_STICKY; }
        startForeground(7301, build("GitHub 连续爬取","准备中…"));
        // 0.140 修复：旧版直接 intent.getStringExtra(EXTRA_URLS).replace(...)，
        // 当系统用 null intent 重启服务（START_NOT_STICKY 下仍可能发生）或 EXTRA_URLS 缺失时，
        // 会抛 NullPointerException 直接崩在 onStartCommand —— 前台服务崩溃比不启动更糟。
        String rawStr = intent==null?null:intent.getStringExtra(EXTRA_URLS);
        if(rawStr==null) rawStr="";
        String[] raw = rawStr.replace("\r","\n").split("[\n,，;；]+");
        final List<String> urls=new ArrayList<String>();
        for(String u:raw) if(u!=null&&u.trim().length()>0) urls.add(u.trim());
        if(urls.isEmpty()){
            notify_("没有可爬的地址","请先填仓库地址再点「多仓库连续」");
            stopSelf();
            return START_NOT_STICKY;
        }
        final int limIdx=intent==null?1:intent.getIntExtra(EXTRA_LIMIT,1);
        String tk=intent==null?null:intent.getStringExtra(EXTRA_TOKEN);
        final String token=tk==null?"":tk;
        total=urls.size(); done=0; stop=false;
        final RepoCrawl.Limits lim=RepoCrawl.PRESETS[Math.max(0,Math.min(limIdx,RepoCrawl.PRESETS.length-1))];
        new Thread(new Runnable(){ public void run(){
            int ok=0, skip=0, err=0;
            StringBuilder sum=new StringBuilder("连续爬取汇总：\n");
            for(int i=0;i<urls.size()&&!stop;i++){
                final int idx=i+1;
                notify_("爬取 " + idx + "/" + urls.size(), urls.get(i));
                RepoCrawl.Progress pg=new RepoCrawl.Progress(){
                    public void on(int d,int t,String path,String stage){
                        if((d&7)==0) notify_(stage+" "+idx+"/"+urls.size(), path);
                    }
                };
                RepoCrawl.Result r=RepoCrawl.crawl(urls.get(i),token,30000,lim,
                        RepoCrawl.HOME,RepoCrawl.CODELOAD,RepoCrawl.RAW,new RepoCrawl.Filter(),pg);
                done=idx;
                String name=r.info.repo.length()>0?r.info.owner+"-"+r.info.repo:("仓库"+idx);
                if(r.err.length()>0){
                    err++;
                    sum.append("✗ ").append(name).append("：").append(r.err.split("\n")[0]).append('\n');
                    notify_("✗ "+name+" 没爬到", r.err.split("\n")[0]);
                } else {
                    File f=writeTxt(name,r.txt);
                    ok++; skip+=r.skipCount+r.errCount;
                    sum.append("✓ ").append(name).append("：").append(r.okCount).append(" 文件 / ")
                       .append(f.length()).append(" B ★").append(r.info.stars).append(" ")
                       .append(r.info.language.length()>0?r.info.language:"")
                       .append(r.noiseCount>0?"（略过 "+r.noiseCount+" 依赖/产物）":"").append('\n');
                    notify_("✓ "+name+" 完成", r.okCount+" 个源码文件 → "+f.getName());
                    DownloadNotice.message(RepoQueueService.this,
                            "✓ "+name+" 完整代码已存",
                            r.info.line()+"\n文件："+f.getAbsolutePath());
                }
                // 礼貌间隔：网页侧也有 429 保护，仓库之间留一点，不猛冲
                if(i+1<urls.size()&&!stop) try{ Thread.sleep(1200); }catch(Exception ignore){}
            }
            sum.append("\n成功 ").append(ok).append(" / 跳过或失败 ").append(skip+err)
               .append(" / 共 ").append(urls.size()).append(" 个。");
            notify_("连续爬取结束", sum.toString().replace('\n',' '));
            DownloadNotice.message(RepoQueueService.this,"GitHub 连续爬取结束",sum.toString());
            // 0.140 修复：结束前先撤掉前台通知，否则通知栏会一直挂着「进行中」的常驻条目。
            try{ stopForeground(true); }catch(Throwable ignore){}
            stopSelf();
        }}).start();
        return START_NOT_STICKY;
    }

    private File writeTxt(String name,String txt){
        File d=new File(getFilesDir(),"shared"); if(!d.exists()) d.mkdirs();
        File f=new File(d,"github_"+name.replaceAll("[^A-Za-z0-9_.-]","_")+"_完整代码.txt");
        try{
            f.setWritable(true,false);
            Store.writeBytes(this,f,(txt==null?"":txt).getBytes("UTF-8"));
            f.setReadOnly();
        }catch(Exception e){
            OpLog.add("连续爬取写盘失败 "+name+"："+e.getMessage());
        }
        return f;
    }
    private void notify_(String title,String text){
        NotificationManager nm=(NotificationManager)getSystemService(Context.NOTIFICATION_SERVICE);
        if(nm!=null) nm.notify(7301,build(title,text));
    }
    private Notification build(String title,String text){
        Notification.Builder b=new Notification.Builder(this);
        if(Build.VERSION.SDK_INT>=26){
            try{
                b=(Notification.Builder)Notification.Builder.class
                        .getConstructor(Context.class,String.class).newInstance(this,CHANNEL);
            }catch(Throwable ignore){}
        }
        b.setSmallIcon(getApplicationInfo().icon)
         .setContentTitle(title).setContentText(text.length()>140?text.substring(0,140):text)
         .setOngoing(true).setOnlyAlertOnce(true);
        return b.build();
    }

    public static String note(){
        return "多仓库地址换行填 → 前台服务逐个真爬完整代码 → 每个写一份平铺纯 TXT 并发通知，"
             + "结束再发汇总（★★ / 语言 / 文件数 / 跳过失败）。Android 13+ 先申请通知权限；"
             + "仓库之间自带 1.2 秒礼貌间隔，遇 429 可加大档位再排。"
             + "如实：部分 ROM 划掉后台仍会回收前台服务，已完成的那几份不丢，回来再排剩下的即可。";
    }
}


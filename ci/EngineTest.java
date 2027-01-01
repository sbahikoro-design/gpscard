package com.bs.cleaner;
import java.io.*; import java.nio.file.*; import java.util.*;
public class EngineTest {
  static File root; static long now=System.currentTimeMillis(); static int n;
  static void ok(boolean b,String m){ if(!b) throw new AssertionError(m); n++; System.out.println("OK  "+m); }
  static File w(String p,byte[] b,int days)throws Exception{File f=new File(root,p);f.getParentFile().mkdirs();Files.write(f.toPath(),b);f.setLastModified(now-days*ScanEngine.DAY);return f;}
  static byte[] r(int seed,int n){byte[] b=new byte[n];new Random(seed).nextBytes(b);return b;}
  static Item get(ScanEngine.Result r,String end){for(Item i:r.items)if(i.path.endsWith(end))return i;return null;}
  static ScanEngine.Host h=new ScanEngine.Host(){public InputStream open(Item i)throws IOException{return new FileInputStream(i.file);}public void progress(String a,int b,long c){}public boolean cancelled(){return false;}public boolean apkInstalled(Item i){return i.name.startsWith("inst");}};
  public static void main(String[] a)throws Exception{
    root=Files.createTempDirectory("bs").toFile();
    byte[] p=r(1,200000);
    w("DCIM/Camera/p.jpg",p,5);w("Download/p (1).jpg",p,9);w("Android/media/com.whatsapp/p.jpg",p,20);
    byte[] q=p.clone();q[199999]^=1;w("Pictures/presque.jpg",q,3);
    w("DCIM/.trashed-123-p.jpg",p,30);w("Android/data/x/p.jpg",p,3);
    w("jeu/a.bin",r(2,50000),3);w("jeu/b.bin",r(2,50000),3);
    w("Download/inst.apk",r(3,30000),1);w("Download/new.apk",r(4,31000),1);
    w("Download/film.crdownload",r(5,1000),0);w("Download/vieux.part",r(6,1000),4);
    w("Download/cours.pdf",r(7,40000),120);
    new File(root,"Projets/vide/vide2").mkdirs();new File(root,"Music").mkdirs();
    try(RandomAccessFile f=new RandomAccessFile(new File(root,"Movies.mp4"),"rw")){f.setLength(60L<<20);}
    List<File> roots=List.of(root);
    ScanEngine.Result s=ScanEngine.scanFiles(roots,h,now);
    Item cam=get(s,"Camera/p.jpg"),dl=get(s,"p (1).jpg"),wa=get(s,"whatsapp/p.jpg");
    ok(cam.keeper&&dl.has(Item.DUP)&&wa.has(Item.DUP),"3 copies reconnues, celle de l'appareil photo gardée");
    ok(!get(s,"presque.jpg").has(Item.DUP),"un octet différent = pas un doublon");
    ok(get(s,".trashed-123-p.jpg")==null&&get(s,"data/x/p.jpg")==null,"corbeille Android et Android/data ignorés");
    ok(get(s,"Movies.mp4").has(Item.BIG),"gros fichier");
    ok(!get(s,"film.crdownload").has(Item.TEMP)&&get(s,"vieux.part").has(Item.TEMP),"téléchargement en cours protégé");
    ok(get(s,"cours.pdf").has(Item.OLD),"vieux téléchargement");
    ok(get(s,"vide/vide2").has(Item.EMPTY)&&get(s,"Projets/vide").has(Item.EMPTY)&&get(s,"/Music")==null,"dossiers vides, sauf dossiers standard");
    ScanEngine.smartSelect(s.items);
    ok(!cam.selected&&dl.selected&&wa.selected,"sélection intelligente : une copie reste");
    ok(!get(s,"jeu/a.bin").selected&&!get(s,"jeu/b.bin").selected,"données de jeu jamais cochées");
    ok(get(s,"inst.apk").selected&&!get(s,"new.apk").selected,"seul l'APK déjà installé est coché");
    ok(!get(s,"cours.pdf").selected&&!get(s,"Movies.mp4").selected,"documents et vidéos jamais cochés");
    ok(ScanEngine.lastCopy(cam,s.items),"dernière copie protégée");
    ok(Trash.put(dl.file,roots,now)&&!dl.file.exists(),"mise à la corbeille");
    ScanEngine.Result s2=ScanEngine.scanFiles(roots,h,now);
    ok(get(s2,".data")==null&&get(s2,".fiche")==null,"corbeille exclue de l'analyse");
    w("Download/p (1).jpg",r(9,10),0);
    File back=Trash.restore(Trash.list(roots).get(0));
    ok(Arrays.equals(Files.readAllBytes(back.toPath()),p)&&!back.equals(dl.file)&&dl.file.length()==10,"restauration intacte, sans écraser");
    Trash.put(wa.file,roots,now-31*ScanEngine.DAY);Trash.put(back,roots,now);Trash.expire(roots,now);
    ok(Trash.list(roots).size()==1,"effacement après 30 jours seulement");
    s.items.remove(dl);s.items.remove(wa);ScanEngine.regroup(s.items);
    ok(!cam.has(Item.DUP),"copie devenue unique");
    List<Item> ph=new ArrayList<>();for(int i=0;i<4;i++)ph.add(new Item(new File("x"+i),null,"x"+i,"x"+i,100+i,1));
    int g=ScanEngine.similar(ph,new long[]{0xFF00FF00FFL,0xFF00FF00FDL,0x0F0F0F0F0F0F0F0FL,0},new float[]{1,1,1,1},new int[]{10,20,10,10});
    ok(g==1&&ph.get(1).simBest&&!ph.get(2).has(Item.SIMILAR)&&!ph.get(3).has(Item.SIMILAR),"photos similaires groupées");
    System.out.println(n+" tests réussis");
  }
}

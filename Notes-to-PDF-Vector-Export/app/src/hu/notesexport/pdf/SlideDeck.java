package hu.notesexport.pdf;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.zip.*;

final class SlideDeck {
    static final long WIDTH=12192000,HEIGHT=6858000;
    private static final String P="http://schemas.openxmlformats.org/presentationml/2006/main";
    private static final String A="http://schemas.openxmlformats.org/drawingml/2006/main";
    private static final String R="http://schemas.openxmlformats.org/officeDocument/2006/relationships";
    private static final String CT="application/vnd.openxmlformats-officedocument.presentationml.";
    private static final String XML="<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>";
    static final class Image {
        final byte[] png;final int width,height;
        Image(byte[] png,int width,int height){this.png=png;this.width=width;this.height=height;}
    }
    interface ImageSource { Image page(int index)throws IOException; }
    private static String namespaces(){return " xmlns:p=\""+P+"\" xmlns:a=\""+A+"\" xmlns:r=\""+R+"\"";}
    private static String rels(String s){return XML+"<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"+s+"</Relationships>";}
    private static String rel(String id,String type,String target){return "<Relationship Id=\""+id+"\" Type=\""+R+"/"+type+"\" Target=\""+target+"\"/>";}
    private static String type(String part,String type){return "<Override PartName=\"/"+part+"\" ContentType=\""+type+"\"/>";}
    private static String tree(String content){
        return "<p:spTree><p:nvGrpSpPr><p:cNvPr id=\"1\" name=\"\"/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"0\" cy=\"0\"/><a:chOff x=\"0\" y=\"0\"/><a:chExt cx=\"0\" cy=\"0\"/></a:xfrm></p:grpSpPr>"+content+"</p:spTree>";
    }
    private static String mapping(){return "<p:clrMap accent1=\"accent1\" accent2=\"accent2\" accent3=\"accent3\" accent4=\"accent4\" accent5=\"accent5\" accent6=\"accent6\" bg1=\"lt1\" bg2=\"lt2\" folHlink=\"folHlink\" hlink=\"hlink\" tx1=\"dk1\" tx2=\"dk2\"/>";}
    private static String clrOverride(){return "<p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr>";}
    private static String theme(){
        String[] names={"dk1","lt1","dk2","lt2","accent1","accent2","accent3","accent4","accent5","accent6","hlink","folHlink"};
        String[] colors={"000000","FFFFFF","1F2937","F3F4F6","174D44","2563EB","16A34A","B45309","7C3AED","DC2626","0563C1","954F72"};
        StringBuilder scheme=new StringBuilder("<a:clrScheme name=\"Notes\">");
        for(int i=0;i<names.length;i++)scheme.append("<a:").append(names[i]).append("><a:srgbClr val=\"").append(colors[i]).append("\"/></a:").append(names[i]).append(">");
        scheme.append("</a:clrScheme>");
        String font="<a:latin typeface=\"Arial\"/><a:ea typeface=\"\"/><a:cs typeface=\"\"/>";
        String fill="<a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill>";
        String line="<a:ln w=\"12700\">"+fill+"<a:prstDash val=\"solid\"/></a:ln>";
        String effect="<a:effectStyle><a:effectLst/></a:effectStyle>";
        return XML+"<a:theme xmlns:a=\""+A+"\" name=\"Notes\"><a:themeElements>"+scheme+
            "<a:fontScheme name=\"Notes\"><a:majorFont>"+font+"</a:majorFont><a:minorFont>"+font+"</a:minorFont></a:fontScheme>"+
            "<a:fmtScheme name=\"Notes\"><a:fillStyleLst>"+fill+fill+fill+"</a:fillStyleLst><a:lnStyleLst>"+line+line+line+
            "</a:lnStyleLst><a:effectStyleLst>"+effect+effect+effect+"</a:effectStyleLst><a:bgFillStyleLst>"+fill+fill+fill+
            "</a:bgFillStyleLst></a:fmtScheme></a:themeElements></a:theme>";
    }
    static long[] fit(int width,int height){
        if(width<1||height<1)throw new IllegalArgumentException("Invalid slide image");
        double s=Math.min((double)WIDTH/width,(double)HEIGHT/height);
        long w=Math.max(1,Math.min(WIDTH,Math.round(width*s))),h=Math.max(1,Math.min(HEIGHT,Math.round(height*s)));
        return new long[]{(WIDTH-w)/2,(HEIGHT-h)/2,w,h};
    }
    static void write(OutputStream output,int count,ImageSource images)throws IOException{
        if(count<1||count>50)throw new IOException("Slide limit");
        try(ZipOutputStream zip=new ZipOutputStream(output)){
            StringBuilder types=new StringBuilder(XML+"<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Default Extension=\"png\" ContentType=\"image/png\"/>");
            types.append(type("ppt/presentation.xml",CT+"presentation.main+xml")).append(type("ppt/slideMasters/slideMaster1.xml",CT+"slideMaster+xml")).append(type("ppt/slideLayouts/slideLayout1.xml",CT+"slideLayout+xml")).append(type("ppt/theme/theme1.xml","application/vnd.openxmlformats-officedocument.theme+xml"));
            StringBuilder ids=new StringBuilder(),links=new StringBuilder(rel("rId1","slideMaster","slideMasters/slideMaster1.xml"));
            for(int i=1;i<=count;i++){types.append(type("ppt/slides/slide"+i+".xml",CT+"slide+xml"));ids.append("<p:sldId id=\"").append(255+i).append("\" r:id=\"rId").append(i+1).append("\"/>");links.append(rel("rId"+(i+1),"slide","slides/slide"+i+".xml"));}
            entry(zip,"[Content_Types].xml",types.append("</Types>").toString());
            entry(zip,"_rels/.rels",rels(rel("rId1","officeDocument","ppt/presentation.xml")));
            entry(zip,"ppt/presentation.xml",XML+"<p:presentation"+namespaces()+"><p:sldMasterIdLst><p:sldMasterId id=\"2147483648\" r:id=\"rId1\"/></p:sldMasterIdLst><p:sldIdLst>"+ids+"</p:sldIdLst><p:sldSz cx=\""+WIDTH+"\" cy=\""+HEIGHT+"\" type=\"screen16x9\"/><p:notesSz cx=\"6858000\" cy=\"9144000\"/></p:presentation>");
            entry(zip,"ppt/_rels/presentation.xml.rels",rels(links.toString()));
            entry(zip,"ppt/theme/theme1.xml",theme());
            entry(zip,"ppt/slideMasters/slideMaster1.xml",XML+"<p:sldMaster"+namespaces()+"><p:cSld>"+tree("")+"</p:cSld>"+mapping()+"<p:sldLayoutIdLst><p:sldLayoutId id=\"2147483649\" r:id=\"rId1\"/></p:sldLayoutIdLst><p:txStyles><p:titleStyle/><p:bodyStyle/><p:otherStyle/></p:txStyles></p:sldMaster>");
            entry(zip,"ppt/slideMasters/_rels/slideMaster1.xml.rels",rels(rel("rId1","slideLayout","../slideLayouts/slideLayout1.xml")+rel("rId2","theme","../theme/theme1.xml")));
            entry(zip,"ppt/slideLayouts/slideLayout1.xml",XML+"<p:sldLayout"+namespaces()+" type=\"blank\" preserve=\"1\"><p:cSld name=\"Blank\">"+tree("")+"</p:cSld>"+clrOverride()+"</p:sldLayout>");
            entry(zip,"ppt/slideLayouts/_rels/slideLayout1.xml.rels",rels(rel("rId1","slideMaster","../slideMasters/slideMaster1.xml")));
            for(int i=1;i<=count;i++){
                Image image=images.page(i-1);if(image==null||image.png==null||image.png.length<8||image.png.length>20000000)throw new IOException("Invalid slide image");
                long[] f=fit(image.width,image.height);
                String picture="<p:pic><p:nvPicPr><p:cNvPr id=\"2\" name=\"Page "+i+"\"/><p:cNvPicPr><a:picLocks noChangeAspect=\"1\"/></p:cNvPicPr><p:nvPr/></p:nvPicPr><p:blipFill><a:blip r:embed=\"rId2\"/><a:stretch><a:fillRect/></a:stretch></p:blipFill><p:spPr><a:xfrm><a:off x=\""+f[0]+"\" y=\""+f[1]+"\"/><a:ext cx=\""+f[2]+"\" cy=\""+f[3]+"\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></p:spPr></p:pic>";
                String bg="<p:bg><p:bgPr><a:solidFill><a:srgbClr val=\"FFFFFF\"/></a:solidFill><a:effectLst/></p:bgPr></p:bg>";
                entry(zip,"ppt/slides/slide"+i+".xml",XML+"<p:sld"+namespaces()+"><p:cSld>"+bg+tree(picture)+"</p:cSld>"+clrOverride()+"</p:sld>");
                entry(zip,"ppt/slides/_rels/slide"+i+".xml.rels",rels(rel("rId1","slideLayout","../slideLayouts/slideLayout1.xml")+rel("rId2","image","../media/image"+i+".png")));
                bytes(zip,"ppt/media/image"+i+".png",image.png);
            }
        }
    }
    private static void entry(ZipOutputStream z,String name,String value)throws IOException{bytes(z,name,value.getBytes(StandardCharsets.UTF_8));}
    private static void bytes(ZipOutputStream z,String name,byte[] value)throws IOException{z.putNextEntry(new ZipEntry(name));z.write(value);z.closeEntry();}
}

package hu.notesexport.pdf;

import android.content.Context;
import android.graphics.*;
import android.graphics.pdf.PdfRenderer;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import java.io.*;

final class ImageOcr {
    private static final int MAX_PIXELS=6000000;
    private static String recognize(Bitmap bitmap)throws Exception{
        TextRecognizer recognizer=TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        try{
            return Tasks.await(recognizer.process(InputImage.fromBitmap(bitmap,0))).getText();
        }finally{recognizer.close();bitmap.recycle();}
    }
    static String fromPdf(File file,int page)throws Exception{
        if(file==null||page<1)throw new IOException("Missing PDF");
        Bitmap bitmap=null;
        try(ParcelFileDescriptor fd=ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY);PdfRenderer renderer=new PdfRenderer(fd)){
            if(page>renderer.getPageCount())throw new IOException("Page out of range");
            try(PdfRenderer.Page p=renderer.openPage(page-1)){
                int[] s=ExportDimensions.fit(p.getWidth(),p.getHeight(),200,MAX_PIXELS);
                bitmap=Bitmap.createBitmap(s[0],s[1],Bitmap.Config.ARGB_8888);
                bitmap.eraseColor(Color.WHITE);
                p.render(bitmap,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
            }
        }catch(Exception|OutOfMemoryError ex){if(bitmap!=null)bitmap.recycle();throw ex;}
        return recognize(bitmap);
    }
    static String fromImage(Context c,Uri uri)throws Exception{
        Bitmap bitmap;
        if(Build.VERSION.SDK_INT>=28){
            bitmap=ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.getContentResolver(),uri),(decoder,info,source)->{
                int[] s=ExportDimensions.fit(info.getSize().getWidth(),info.getSize().getHeight(),72,MAX_PIXELS);
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);decoder.setTargetSize(s[0],s[1]);
            });
        }else{
            BitmapFactory.Options opts=new BitmapFactory.Options();opts.inJustDecodeBounds=true;
            try(InputStream in=c.getContentResolver().openInputStream(uri)){if(in==null)throw new IOException();BitmapFactory.decodeStream(in,null,opts);}
            if(opts.outWidth<1||opts.outHeight<1)throw new IOException("Invalid image");
            int sample=1;
            while((long)Math.ceil(opts.outWidth/(double)sample)*(long)Math.ceil(opts.outHeight/(double)sample)>MAX_PIXELS||
                Math.max(opts.outWidth,opts.outHeight)/(double)sample>16384)sample*=2;
            opts.inJustDecodeBounds=false;opts.inSampleSize=sample;opts.inPreferredConfig=Bitmap.Config.ARGB_8888;
            try(InputStream in=c.getContentResolver().openInputStream(uri)){bitmap=BitmapFactory.decodeStream(in,null,opts);}
            if(bitmap==null)throw new IOException("Cannot decode image");
            int orientation=ExifInterface.ORIENTATION_NORMAL;
            try(InputStream in=c.getContentResolver().openInputStream(uri)){if(in!=null)orientation=new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION,ExifInterface.ORIENTATION_NORMAL);}
            catch(IOException ignored){}
            Matrix matrix=new Matrix();
            switch(orientation){
                case ExifInterface.ORIENTATION_FLIP_HORIZONTAL:matrix.setScale(-1,1);break;
                case ExifInterface.ORIENTATION_ROTATE_180:matrix.setRotate(180);break;
                case ExifInterface.ORIENTATION_FLIP_VERTICAL:matrix.setScale(1,-1);break;
                case ExifInterface.ORIENTATION_TRANSPOSE:matrix.setRotate(90);matrix.postScale(-1,1);break;
                case ExifInterface.ORIENTATION_ROTATE_90:matrix.setRotate(90);break;
                case ExifInterface.ORIENTATION_TRANSVERSE:matrix.setRotate(270);matrix.postScale(-1,1);break;
                case ExifInterface.ORIENTATION_ROTATE_270:matrix.setRotate(270);break;
            }
            if(!matrix.isIdentity()){
                Bitmap rotated=Bitmap.createBitmap(bitmap,0,0,bitmap.getWidth(),bitmap.getHeight(),matrix,true);
                if(rotated!=bitmap)bitmap.recycle();bitmap=rotated;
            }
        }
        if(bitmap==null)throw new IOException("Cannot decode image");
        return recognize(bitmap);
    }
}

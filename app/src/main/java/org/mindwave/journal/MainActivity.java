package org.mindwave.journal;

import android.Manifest;
import android.app.*;
import android.bluetooth.*;
import android.content.pm.PackageManager;
import android.content.Intent;
import android.net.Uri;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** Rebuildable source prototype; not the original v1.6 package. */
public final class MainActivity extends Activity {
  private final Handler ui=new Handler(Looper.getMainLooper());
  private final ArrayList<Double> samples=new ArrayList<>();
  private final ArrayList<Long> times=new ArrayList<>();
  private final ArrayList<Boolean> artifacts=new ArrayList<>();
  private final ArrayList<Integer> markerStarts=new ArrayList<>();
  private LiveEegView trace;
  private BandPowerView bandView;
  private CheckBox excludeArtifacts;
  private int windowSeconds=4;
  private final ArrayList<Marker> markers=new ArrayList<>();
  private final Random rng=new Random();
  private TextView status, analysis;
  private LinearLayout spectrumPanel;
  private EditText patient, purpose, zone, stateField, actionField;
  private Button markButton,recordButton,pauseButton,stopButton;
  private BluetoothSocket socket;
  private volatile boolean receiving=false,demo=false;
  private boolean recording=false,paused=false;
  private int number=1, quality=-1;
  private int referenceInterval=0;
  private boolean previousComparison=false;
  private double phase=0;
  private BufferedWriter raw,events,eventJournal,bandWriter;
  private final int[] lastBands=new int[8];
  private int attention=-1,meditation=-1;
  private File folder;
  private File selectedExportFolder;
  private static final int EXPORT_ZIP_REQUEST=701;
  private static final int IMPORT_LEGACY_ZIP_REQUEST=702;
  private static final UUID SPP=UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
  private static class Marker {
    final int id,start;final long timestamp;
    Marker(int id,int start,long timestamp){this.id=id;this.start=start;this.timestamp=timestamp;}
  }
  @Override public void onCreate(Bundle state){
    super.onCreate(state);
    ScrollView scroll=new ScrollView(this);
    LinearLayout column=new LinearLayout(this);
    column.setPadding(18,18,18,18);column.setOrientation(1);
    scroll.addView(column);setContentView(scroll);
    TextView title=new TextView(this);title.setTextSize(23);title.setText("MindWave EEG Journal");column.addView(title);
    patient=field("Пациент, пусто = no patient",column);
    purpose=field("Цель исследования",column);
    zone=field("Номер зоны (по умолчанию 1)",column);zone.setText("1");
    stateField=field("Состояние (например, глаза открыты)",column);
    actionField=field("Действие (например, сжатие кисти)",column);
    button("Изменить зону / состояние / действие",column,()->setSessionContext());
    status=label("Подключите MindWave Mobile 2 или выберите демо",column);
    button("Найти сопряжённый MindWave",column,()->scan());
    button("Демо",column,()->startDemo());
    LinearLayout buttons=new LinearLayout(this);buttons.setOrientation(0);column.addView(buttons);
    markButton=small("Метка М1",buttons,()->mark());
    recordButton=small("Запись",buttons,()->record());
    pauseButton=small("Пауза",buttons,()->pause());
    stopButton=small("Стоп",buttons,()->stopSession());
    trace=new LiveEegView(this,samples,times,markerStarts,artifacts,this::flagArtifactRange);column.addView(trace);
    bandView=new BandPowerView(this,lastBands);column.addView(bandView);
    excludeArtifacts=new CheckBox(this);
    excludeArtifacts.setText("Не учитывать возможные артефакты");
    excludeArtifacts.setChecked(true);column.addView(excludeArtifacts);
    button("Пометить участок артефактом",column,()->markArtifact());
    button("Выбрать окно анализа (2 / 4 / 8 с)",column,()->chooseWindow());
    button("Выбрать эталон и способ сравнения",column,()->chooseComparison());
    button("Анализ AR между маркерами",column,()->analyze());
    button("Сравнить интервалы из двух сеансов",column,()->chooseArchiveComparison());
    button("Экспорт сеанса в ZIP",column,()->chooseExportSession());
    button("Импорт оригинального сеанса 1.5/1.6 из ZIP",column,()->chooseLegacyImport());
    analysis=label("Метки разделяют интервалы. AR(p) выбирается по BIC.",column);
    spectrumPanel=new LinearLayout(this);spectrumPanel.setOrientation(1);column.addView(spectrumPanel);
    buttonState();
    if(Build.VERSION.SDK_INT>=31 && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED)
      requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT},5);
  }
  private TextView label(String text,LinearLayout box){
    TextView t=new TextView(this);t.setText(text);t.setTextSize(16);t.setPadding(6,12,6,12);box.addView(t);return t;
  }
  private EditText field(String hint,LinearLayout box){
    EditText e=new EditText(this);e.setHint(hint);e.setSingleLine(true);box.addView(e);return e;
  }
  private void button(String caption,LinearLayout box,Runnable action){
    Button b=new Button(this);b.setText(caption);box.addView(b);b.setOnClickListener(v->action.run());
  }
  private Button small(String caption,LinearLayout box,Runnable action){
    Button b=new Button(this);b.setText(caption);
    box.addView(b,new LinearLayout.LayoutParams(0,-2,1));
    b.setOnClickListener(v->action.run());return b;
  }
  private void buttonState(){
    markButton.setEnabled(recording);
    recordButton.setEnabled(!recording||paused);
    pauseButton.setEnabled(recording&&!paused);
    stopButton.setEnabled(recording);
    markButton.setText("Метка М"+number);
  }
  private void scan(){
    try{
      BluetoothAdapter adapter=BluetoothAdapter.getDefaultAdapter();
      if(adapter==null||!adapter.isEnabled()){status.setText("Включите Bluetooth");return;}
      if(Build.VERSION.SDK_INT>=31&&checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED){
        requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT},5);return;
      }
      ArrayList<BluetoothDevice> devices=new ArrayList<>();
      ArrayList<String> names=new ArrayList<>();
      for(BluetoothDevice d:adapter.getBondedDevices()){
        String n=d.getName();
        if(n!=null&&(n.toLowerCase(Locale.ROOT).contains("mindwave")||n.toLowerCase(Locale.ROOT).contains("neurosky"))){
          devices.add(d);names.add(n+" / "+d.getAddress());
        }
      }
      if(devices.isEmpty()){status.setText("Сначала сопрягите MindWave в настройках Android");return;}
      new AlertDialog.Builder(this).setTitle("Выберите MindWave")
        .setItems(names.toArray(new String[0]),(dialog,which)->connect(devices.get(which))).show();
    }catch(Exception ex){status.setText(ex.toString());}
  }
  private synchronized void disconnect(){
    receiving=false;
    if(socket!=null){try{socket.close();}catch(IOException ignored){}socket=null;}
  }
  private void connect(BluetoothDevice device){
    demo=false;disconnect();receiving=true;status.setText("Соединение...");
    new Thread(()->{
      try{
        BluetoothSocket s=device.createRfcommSocketToServiceRecord(SPP);
        synchronized(this){socket=s;}
        s.connect();ui.post(()->status.setText("MindWave подключён"));
        parse(s.getInputStream());
      }catch(Exception ex){ui.post(()->status.setText("Связь потеряна: "+ex.getMessage()));}
    },"mindwave-spp").start();
  }
  private void parse(InputStream in)throws IOException {
    while(receiving){
      if(in.read()!=0xAA)continue;if(in.read()!=0xAA)continue;
      int size=in.read();if(size<0)break;if(size>169)continue;
      byte[] payload=new byte[size];int read=0;
      while(read<size){int n=in.read(payload,read,size-read);if(n<0)throw new EOFException();read+=n;}
      int checksum=in.read();int sum=0;
      for(byte b:payload)sum=(sum+(b&255))&255;
      if(checksum<0)break;if(((~sum)&255)!=checksum)continue;
      for(int i=0;i<size;){
        while(i<size&&(payload[i]&255)==0x55)i++;
        if(i>=size)break;
        int code=payload[i++]&255,n=1;
        if(code>=0x80){if(i>=size)break;n=payload[i++]&255;}
        if(i+n>size)break;
        if(code==0x80&&n==2){
          int value=(short)(((payload[i]&255)<<8)|(payload[i+1]&255));
          ui.post(()->sample(value));
        }else if(code==0x83&&n==24){
          int[] powers=new int[8];
          for(int band=0;band<8;band++){
            int at=i+band*3;
            powers[band]=((payload[at]&255)<<16)|((payload[at+1]&255)<<8)|(payload[at+2]&255);
          }
          long received=System.currentTimeMillis();
          ui.post(()->saveBands(powers,received));
        }else if(code==0x04&&n==1){
          int v=payload[i]&255;ui.post(()->attention=v);
        }else if(code==0x05&&n==1){
          int v=payload[i]&255;ui.post(()->meditation=v);
        }else if(code==0x02&&n==1){
          int q=payload[i]&255;ui.post(()->quality=q);
        }
        i+=n;
      }
    }
  }
  private final Runnable demoTick=new Runnable(){
    @Override public void run(){
      if(!demo)return;
      if(recording&&!paused)for(int i=0;i<32;i++){
        phase+=2*Math.PI*10/512;
        sample((int)(50*Math.sin(phase)+rng.nextGaussian()*9));
      }
      ui.postDelayed(this,62);
    }
  };
  private void startDemo(){
    disconnect();demo=true;quality=0;status.setText("Демо ЭЭГ (не реальные измерения)");
    ui.removeCallbacks(demoTick);ui.post(demoTick);
  }
  private void record(){
    if(recording){paused=false;logEvent("RESUME");buttonState();status.setText("Запись продолжена");return;}
    if(!demo&&(socket==null||!socket.isConnected())){
      status.setText("Подключите гарнитуру или включите демо");return;
    }
    try{
      String id=new SimpleDateFormat("yyyyMMdd_HHmmss",Locale.US).format(new Date());
      folder=new File(getExternalFilesDir(null),"sessions/"+id);
      if(!folder.mkdirs())throw new IOException("Не удалось создать каталог");
      raw=new BufferedWriter(new FileWriter(new File(folder,"raw.csv")));
      events=new BufferedWriter(new FileWriter(new File(folder,"markers.csv")));
      raw.write("index,unix_time_ms,adc,signal_quality\n");
      bandWriter=new BufferedWriter(new FileWriter(new File(folder,"bands.csv")));
      bandWriter.write("unix_time_ms,delta,theta,lowAlpha,highAlpha,lowBeta,highBeta,lowGamma,midGamma,attention,meditation,signal_quality\n");
      eventJournal=new BufferedWriter(new FileWriter(new File(folder,"system_events.csv")));
      eventJournal.write("type,unix_time_ms,elapsed_realtime_ns,next_sample_index\n");
      events.write("marker,at_index,unix_time_ms\n");
      try(BufferedWriter out=new BufferedWriter(new FileWriter(new File(folder,"metadata.txt")))){
        out.write("patient="+(patient.length()==0?"no patient":patient.getText())+"\n");
        out.write("purpose="+purpose.getText()+"\n");
        out.write("study_date="+new SimpleDateFormat("yyyy-MM-dd",Locale.US).format(new Date())+"\n");
        out.write("start_unix_ms="+System.currentTimeMillis()+"\n");
        out.write("zone="+zone.getText()+"\n");
        out.write("source="+(demo?"DEMO_SYNTHETIC":"MINDWAVE_SPP")+"\n");
      }
      samples.clear();times.clear();artifacts.clear();markerStarts.clear();markers.clear();number=1;recording=true;paused=false;
      trace.invalidate();
      status.setText("Сеанс "+id);logEvent("START");buttonState();
    }catch(Exception ex){status.setText("Ошибка записи: "+ex.getMessage());}
  }
  private void sample(int adc){
    if(!recording||paused)return;
    int index=samples.size();long timestamp=System.currentTimeMillis();
    try{
      raw.write(index+","+timestamp+","+adc+","+quality+"\n");
      samples.add((double)adc);
      times.add(timestamp);
      artifacts.add(quality >= 50 || Math.abs(adc) > 12000);
      if(index%32==0)trace.invalidate();
      if(index%512==0){raw.flush();status.setText("ЭЭГ: "+index+" отсчётов");}
    }catch(IOException ex){status.setText("Ошибка файла: "+ex.getMessage());}
  }
  private void saveBands(int[] powers,long received){
    System.arraycopy(powers,0,lastBands,0,8);
    if(bandView!=null)bandView.invalidate();
    if(!recording||paused||bandWriter==null)return;
    try{
      bandWriter.write(Long.toString(received));
      for(int value:powers)bandWriter.write(","+value);
      bandWriter.write(","+attention+","+meditation+","+quality+"\n");
      bandWriter.flush();
    }catch(IOException ex){status.setText("Ошибка данных ритмов: "+ex.getMessage());}
  }
  private void mark(){
    if(!recording)return;
    Marker m=new Marker(number++,samples.size(),System.currentTimeMillis());markers.add(m);markerStarts.add(m.start);trace.invalidate();
    try{events.write(m.id+","+m.start+","+m.timestamp+"\n");events.flush();}
    catch(IOException ex){status.setText(ex.toString());}
    status.setText("Метка М"+m.id);buttonState();
  }
  private void setSessionContext(){
    if(!recording){status.setText("Условия применятся при следующей записи");return;}
    String z=zone.getText().toString().trim();
    if(z.isEmpty())z="1";
    String state=stateField.getText().toString().replace(",",";").replace("\n"," ");
    String action=actionField.getText().toString().replace(",",";").replace("\n"," ");
    logEvent("ZONE_"+z);
    logEvent("STATE_"+state);
    logEvent("ACTION_"+action);
    status.setText("Контекст исследования сохранён для "+samples.size()+" отсчёта");
  }
  private void logEvent(String type){
    if(eventJournal==null||!recording)return;
    try {
      eventJournal.write(type+","+System.currentTimeMillis()+","+
        SystemClock.elapsedRealtimeNanos()+","+samples.size()+"\n");
      eventJournal.flush();
    } catch(IOException ex){status.setText("Ошибка журнала: "+ex.getMessage());}
  }
  private void pause(){if(recording){logEvent("PAUSE");paused=true;status.setText("Пауза");buttonState();}}
  private void stopSession(){
    if(!recording)return;
    logEvent("STOP");recording=false;paused=false;
    try{raw.close();events.close();if(eventJournal!=null)eventJournal.close();if(bandWriter!=null)bandWriter.close();}catch(Exception ignored){}
    buttonState();status.setText("Сеанс сохранён: "+samples.size()+" отсчётов");
    if(!markers.isEmpty())editComments();
  }
  private void editComments(){
    LinearLayout layout=new LinearLayout(this);layout.setOrientation(1);
    ArrayList<EditText> fields=new ArrayList<>();
    for(Marker marker:markers){EditText e=new EditText(this);e.setHint("М"+marker.id+": комментарий к действию");layout.addView(e);fields.add(e);}
    new AlertDialog.Builder(this).setTitle("Комментарии после записи").setView(layout)
      .setPositiveButton("Сохранить",(d,w)->{
        try(BufferedWriter out=new BufferedWriter(new FileWriter(new File(folder,"comments.csv")))){
          out.write("marker,comment\n");
          for(int i=0;i<fields.size();i++)
            out.write(markers.get(i).id+",\""+fields.get(i).getText().toString().replace("\"","\"\"")+"\"\n");
        }catch(IOException ex){status.setText(ex.toString());}
      }).setNegativeButton("Пропустить",null).show();
  }
  private void chooseWindow(){
    String[] choices={"2 секунды","4 секунды","8 секунд"};
    int selected=windowSeconds==2?0:(windowSeconds==4?1:2);
    new AlertDialog.Builder(this).setTitle("Окно анализа AR / спектра")
      .setSingleChoiceItems(choices,selected,(d,index)->{
        windowSeconds=index==0?2:(index==1?4:8);
        d.dismiss();analyze();
      }).setNegativeButton("Отмена",null).show();
  }
  private void flagArtifactRange(int a,int b){
    if(recording){status.setText("Остановите запись перед выделением артефакта");return;}
    if(folder==null||a<0||b>artifacts.size()||a>=b){status.setText("Неверные границы артефакта");return;}
    try{
      for(int i=a;i<b;i++)artifacts.set(i,true);
      try(BufferedWriter out=new BufferedWriter(new FileWriter(new File(folder,"manual_artifacts.csv"),true))){
        out.write(a+","+b+",manual,"+System.currentTimeMillis()+"\n");
      }
      trace.invalidate();status.setText("Артефакт: отсчёты "+a+"–"+b);analyze();
    }catch(IOException ex){status.setText("Ошибка сохранения артефакта: "+ex.getMessage());}
  }
  private void markArtifact(){
    if(recording){status.setText("Отмечайте артефакты после Стоп");return;}
    if(samples.size()<2){status.setText("Нет данных для отметки");return;}
    LinearLayout layout=new LinearLayout(this);layout.setOrientation(1);
    EditText from=field("Начало участка (номер отсчёта)",layout);
    EditText to=field("Конец участка (номер отсчёта)",layout);
    from.setInputType(2);to.setInputType(2);
    new AlertDialog.Builder(this).setTitle("Ручной артефакт")
      .setView(layout).setPositiveButton("Отметить",(d,w)->{
        try{
          int a=Integer.parseInt(from.getText().toString());
          int b=Integer.parseInt(to.getText().toString());
          flagArtifactRange(a,b);
        }catch(Exception error){status.setText("Ошибка границ: "+error.getMessage());}
      }).setNegativeButton("Отмена",null).show();
  }
  private void chooseComparison(){
    if(markers.size()<2){analysis.setText("Для выбора эталона требуется не менее двух меток");return;}
    ArrayList<String> names=new ArrayList<>();
    for(int i=0;i<markers.size()-1;i++)
      names.add("М"+markers.get(i).id+"–М"+markers.get(i+1).id);
    String[] options={"Относительно эталона","Относительно предыдущего интервала"};
    new AlertDialog.Builder(this).setTitle("Способ сравнения")
      .setSingleChoiceItems(options,previousComparison?1:0,(dialog,mode)->{
        previousComparison=(mode==1);dialog.dismiss();
        if(previousComparison){analyze();return;}
        new AlertDialog.Builder(this).setTitle("Эталонный интервал")
          .setSingleChoiceItems(names.toArray(new String[0]),referenceInterval,(d,selected)->{
            referenceInterval=selected;d.dismiss();analyze();
          }).setNegativeButton("Отмена",null).show();
      }).setNegativeButton("Отмена",null).show();
  }
  private void chooseLegacyImport(){
    if(recording){status.setText("Для импорта завершите запись");return;}
    Intent select=new Intent(Intent.ACTION_OPEN_DOCUMENT);
    select.addCategory(Intent.CATEGORY_OPENABLE);
    select.setType("application/zip");
    select.putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"application/zip","application/x-zip-compressed","application/octet-stream"});
    startActivityForResult(select,IMPORT_LEGACY_ZIP_REQUEST);
  }
  private void importLegacy(Uri file){
    String currentPatient=patient.getText().toString().trim();
    if(currentPatient.isEmpty())currentPatient="no patient";
    final String patientId=currentPatient;
    status.setText("Читаю оригинальный ZIP без изменения данных...");
    new Thread(()->{
      try(InputStream in=getContentResolver().openInputStream(file)){
        if(in==null)throw new IOException("Файл недоступен");
        LegacySessionImporter.Result imported=LegacySessionImporter.importZip(in,
          new File(getExternalFilesDir(null),"sessions"),patientId);
        ui.post(()->{
          status.setText("Импорт: "+imported.samples+" отсчётов, "+imported.markerBoundaries+
            " границ, пациент "+patientId+"; оригинальный ZIP сохранён");
          if(!imported.absoluteTimestamps)
            analysis.setText("В исходном CSV не удалось подтвердить абсолютное время. Исходный ZIP сохранён; проверьте часы сеанса до анализа.");
        });
      }catch(Exception ex){ui.post(()->status.setText("Ошибка импорта: "+ex.getMessage()));}
    },"legacy-import").start();
  }
  private void chooseExportSession(){
    String patientId=patient.getText().toString().trim();
    if(patientId.isEmpty())patientId="no patient";
    List<File> matches=SessionArchive.listForPatient(
      new File(getExternalFilesDir(null),"sessions"),patientId);
    if(matches.isEmpty()){status.setText("Сеансов для экспорта нет");return;}
    String[] labels=new String[matches.size()];
    for(int i=0;i<matches.size();i++)labels[i]=matches.get(i).getName();
    new AlertDialog.Builder(this).setTitle("Экспорт ZIP · "+patientId)
      .setItems(labels,(d,i)->{
        selectedExportFolder=matches.get(i);
        Intent save=new Intent(Intent.ACTION_CREATE_DOCUMENT);
        save.addCategory(Intent.CATEGORY_OPENABLE);
        save.setType("application/zip");
        save.putExtra(Intent.EXTRA_TITLE,"EEG_"+selectedExportFolder.getName()+".zip");
        startActivityForResult(save,EXPORT_ZIP_REQUEST);
      }).setNegativeButton("Отмена",null).show();
  }
  @Override protected void onActivityResult(int request,int result,Intent data){
    super.onActivityResult(request,result,data);
    if(request==IMPORT_LEGACY_ZIP_REQUEST){
      if(result==RESULT_OK&&data!=null&&data.getData()!=null)importLegacy(data.getData());
      return;
    }
    if(request!=EXPORT_ZIP_REQUEST||result!=RESULT_OK||data==null||
        data.getData()==null||selectedExportFolder==null)return;
    Uri destination=data.getData();File source=selectedExportFolder;
    status.setText("Экспортирую "+source.getName()+"...");
    new Thread(()->{
      try(OutputStream output=getContentResolver().openOutputStream(destination)){
        if(output==null)throw new IOException("Не удалось открыть файл назначения");
        try(ZipOutputStream zip=new ZipOutputStream(output)){
          File[] children=source.listFiles();
          if(children==null)throw new IOException("Пустой сеанс");
          byte[] buffer=new byte[16384];
          for(File file:children)if(file.isFile()){
            ZipEntry entry=new ZipEntry(file.getName());zip.putNextEntry(entry);
            try(InputStream input=new FileInputStream(file)){
              int n;while((n=input.read(buffer))!=-1)zip.write(buffer,0,n);
            }
            zip.closeEntry();
          }
        }
        ui.post(()->status.setText("ZIP экспортирован: "+source.getName()));
      }catch(Exception ex){
        ui.post(()->status.setText("Ошибка экспорта: "+ex.getMessage()));
      }
    },"zip-export").start();
  }
  private interface IntervalSelected { void selected(int index); }
  private void chooseArchiveComparison(){
    String patientId=patient.getText().toString().trim();
    if(patientId.isEmpty())patientId="no patient";
    List<File> all=SessionArchive.listForPatient(
      new File(getExternalFilesDir(null),"sessions"),patientId);
    if(all.isEmpty()){analysis.setText("В архиве нет сеансов для "+patientId);return;}
    String[] captions=new String[all.size()];
    for(int i=0;i<all.size();i++)captions[i]=all.get(i).getName();
    new AlertDialog.Builder(this).setTitle("Сеанс A — "+patientId)
      .setItems(captions,(d,first)->new AlertDialog.Builder(this)
        .setTitle("Сеанс B — "+patient.getText())
        .setItems(captions,(dialog,second)->loadComparison(all.get(first),all.get(second)))
        .setNegativeButton("Отмена",null).show())
      .setNegativeButton("Отмена",null).show();
  }
  private void loadComparison(File a,File b){
    analysis.setText("Читаю сеансы из архива...");
    new Thread(()->{
      try{
        SessionArchive.Session left=SessionArchive.read(a),right=SessionArchive.read(b);
        ui.post(()->pickInterval(left,"Интервал сеанса A",i->
          pickInterval(right,"Интервал сеанса B",j->
            runComparison(left,right,i,j))));
      }catch(Exception ex){ui.post(()->analysis.setText("Ошибка архива: "+ex.getMessage()));}
    },"archive-read").start();
  }
  private void pickInterval(SessionArchive.Session s,String title,IntervalSelected selected){
    int count=s.markers.size()-1;
    if(count<1){analysis.setText("Для сеанса "+s.id+" нужны минимум две метки");return;}
    String[] captions=new String[count];
    for(int i=0;i<count;i++)captions[i]=s.intervalName(i);
    new AlertDialog.Builder(this).setTitle(title)
      .setItems(captions,(dialog,index)->selected.selected(index))
      .setNegativeButton("Отмена",null).show();
  }
  private void runComparison(SessionArchive.Session a,SessionArchive.Session b,int i,int j){
    int sec=windowSeconds;boolean exclude=excludeArtifacts.isChecked();
    analysis.setText("Сравниваю выбранные интервалы...");
    new Thread(()->{
      try{
        if(!a.source.equals(b.source)){
          ui.post(()->analysis.setText("Сравнение заблокировано: разные источники данных ("+
            a.source+" и "+b.source+"). Синтетические данные нельзя сравнивать с реальной ЭЭГ."));
          return;
        }
        SignalAnalysis.IntervalReport x=a.analyze(i,sec,20,exclude);
        SignalAnalysis.IntervalReport y=b.analyze(j,sec,20,exclude);
        int fromA=a.markers.get(i).sample,toA=a.markers.get(i+1).sample;
        int fromB=b.markers.get(j).sample,toB=b.markers.get(j+1).sample;
        SignalAnalysis.Spectrum spectrumA=SignalAnalysis.spectrumOfInterval(
          a.eeg,a.unixTimeMs,a.suspectedArtifacts,a.segmentIds,fromA,toA,512,512*sec,exclude);
        SignalAnalysis.Spectrum spectrumB=SignalAnalysis.spectrumOfInterval(
          b.eeg,b.unixTimeMs,b.suspectedArtifacts,b.segmentIds,fromB,toB,512,512*sec,exclude);
        StringBuilder output=new StringBuilder("Сравнение "+a.patient+"\n");
        output.append("A: ").append(a.id).append(" / ").append(a.intervalName(i)).append("\n");
        output.append("B: ").append(b.id).append(" / ").append(b.intervalName(j)).append("\n");
        output.append("Окно ").append(sec).append(" с; без артефактов: ").append(exclude).append("\n");
        if(x.medianOrder==null||y.medianOrder==null){
          output.append("Недостаточно непрерывного сигнала для AR-анализа.");
        }else{
          int delta=y.medianOrder-x.medianOrder;
          output.append("Порядок AR: ").append(x.medianOrder)
            .append(" → ").append(y.medianOrder).append(" (Δ=")
            .append(delta>=0?"+":"").append(delta).append(")\n");
          output.append("Нулевой переход ACF: ")
            .append(x.firstAcfZeroLag).append(" → ").append(y.firstAcfZeroLag).append(" отсчётов\n");
          output.append("Пик Фурье: ")
            .append(String.format(Locale.US,"%.2f → %.2f Гц",x.peakFrequencyHz,y.peakFrequencyHz))
            .append("\n");
          output.append("Принятых окон: ").append(x.acceptedWindows).append(" / ")
            .append(y.acceptedWindows).append("\n");
          output.append(delta>0?"Порядок AR возрос.":(delta<0?"Порядок AR снизился.":"Порядок AR не изменился."));
        }
        output.append("\nИсследовательское сравнение, не клинический вывод.");
        ui.post(()->{
          analysis.setText(output.toString());
          spectrumPanel.removeAllViews();
          if(spectrumA!=null && spectrumB!=null)
            spectrumPanel.addView(new SpectrumChartView(this,spectrumA,spectrumB));
          else label("Недостаточно непрерывных участков для двух спектров.",spectrumPanel);
        });
      }catch(Exception ex){ui.post(()->analysis.setText("Ошибка сравнения: "+ex.getMessage()));}
    },"archive-compare").start();
  }
  private void analyze(){
    if(recording){analysis.setText("Сначала завершите запись кнопкой Стоп");return;}
    if(markers.size()<2){analysis.setText("Для сравнения необходимы минимум две метки");return;}
    int n=samples.size();double[] x=new double[n];long[] t=new long[n];boolean[] mask=new boolean[n];
    for(int i=0;i<n;i++){x[i]=samples.get(i);t[i]=times.get(i);mask[i]=artifacts.get(i);}
    int count=markers.size()-1,window=windowSeconds*512, maxOrder=20;
    boolean exclude=excludeArtifacts.isChecked();
    SignalAnalysis.IntervalReport[] reports=new SignalAnalysis.IntervalReport[count];
    StringBuilder sb=new StringBuilder("Окно: "+windowSeconds+" с; AR(p) по BIC; максимум p="+maxOrder);
    sb.append(exclude?"; артефакты исключены.\n":"; артефакты учтены.\n");
    for(int i=0;i<count;i++){
      Marker a=markers.get(i),b=markers.get(i+1);
      try{
        reports[i]=SignalAnalysis.analyzeInterval(x,t,mask,a.start,b.start,
          512.0,window,maxOrder,exclude);
      }catch(Exception ex){sb.append("М").append(a.id).append("–М").append(b.id)
        .append(": ").append(ex.getMessage()).append("\n");}
    }
    int reference=Math.min(referenceInterval,count-1);
    for(int i=0;i<count;i++){
      Marker a=markers.get(i),b=markers.get(i+1);
      sb.append("М").append(a.id).append("–М").append(b.id).append(": ");
      SignalAnalysis.IntervalReport r=reports[i];
      if(r==null||r.medianOrder==null){
        sb.append("не хватает непрерывного сигнала для окна "+windowSeconds+" с\n");continue;
      }
      sb.append("AR(").append(r.medianOrder).append(")");
      int other=previousComparison?i-1:reference;
      if(other>=0 && reports[other]!=null && reports[other].medianOrder!=null){
        int delta=r.medianOrder-reports[other].medianOrder;
        sb.append(", Δp=").append(delta>=0?"+":"").append(delta);
        sb.append(previousComparison?" к предыдущему":" к эталону М"+markers.get(other).id);
      }
      sb.append(", окон: ").append(r.acceptedWindows);
      if(r.firstAcfZeroLag!=null)sb.append(", первый нуль ACF: ").append(r.firstAcfZeroLag);
      if(Double.isFinite(r.peakFrequencyHz))sb.append(", пик: ")
        .append(String.format(Locale.US,"%.2f Гц",r.peakFrequencyHz));
      sb.append("\n");
    }
    sb.append("Границы разрывов/пауз учитываются, исходная ЭЭГ не изменяется.\n");
    sb.append("Исследовательские результаты, не медицинское заключение.");
    analysis.setText(sb.toString());
  }
  @Override protected void onDestroy(){
    if(recording)stopSession();demo=false;ui.removeCallbacks(demoTick);
    disconnect();super.onDestroy();
  }
}

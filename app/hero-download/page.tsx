export default function HeroDownload() {
  return <main style={{minHeight:"100vh",display:"grid",placeContent:"center",textAlign:"center",padding:24,fontFamily:"sans-serif",background:"#fff8e7",color:"#222"}}>
    <h1>QORZ Hero</h1><p>Download the native Android app.</p>
    <a href="/download-apk" download="QORZ-Hero.apk" style={{display:"inline-block",padding:"16px 24px",borderRadius:14,background:"#ff6b00",color:"white",fontWeight:700,textDecoration:"none"}}>Download Hero APK</a>
  </main>;
}

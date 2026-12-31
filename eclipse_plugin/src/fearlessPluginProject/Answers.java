package fearlessPluginProject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/// What the manager answers to one Message, as the program fearlessMessage prints it: words, and the text between them.
/// A zero byte followed by a zero byte is one zero byte of the text; followed by another byte it starts a word, which ends at the next zero byte.
final class Answers{
  record Token(boolean word, byte[] bytes){
    String text(){ return new String(bytes, StandardCharsets.UTF_8); }
    boolean is(String word){ return this.word && text().equals(word+"\n"); }
  }
  private final BufferedInputStream in;
  Answers(InputStream in){ this.in= new BufferedInputStream(in); }
  /// null at the end of the answer
  Token next(){
    try{
      var res= new ByteArrayOutputStream();
      var first= in.read();
      if (first < 0){ return null; }
      if (first != 0){ return text(res, first); }
      var second= in.read();
      if (second == 0){ return text(res, 0); }
      var b= second;
      for (; b > 0; b = in.read()){ res.write(b); }
      return b == 0 ? new Token(true, res.toByteArray()) : null;
    }
    catch (IOException e){ return null; }
  }
  private Token text(ByteArrayOutputStream res, int first) throws IOException{
    res.write(first);
    while (in.available() > 0 && res.size() < 8192){
      in.mark(2);
      var b= in.read();
      if (b != 0){ res.write(b); continue; }
      if (in.read() == 0){ res.write(0); continue; }
      in.reset();
      break;
    }
    return new Token(false, res.toByteArray());
  }
  String rest(){
    var res= new ByteArrayOutputStream();
    for (var t= next(); t != null; t = next()){ res.writeBytes(t.bytes()); }
    return res.toString(StandardCharsets.UTF_8);
  }
}

package uy.viatraslados.conductor;

import java.util.Locale;
import org.json.JSONObject;

/** Passenger copy. Operator controls remain in Spanish. */
final class PassengerNotice {
    private PassengerNotice(){}
    static String phone(String raw){
        String n=raw==null?"":raw.trim().replaceAll("[\\s().-]","");
        if(n.matches("9[0-9]{7}"))n="+598"+n;
        else if(n.matches("(?:\\+|00)?59809[0-9]{7}"))n="+598"+n.substring(n.length()-8);
        return CommercialShareFlow.recipient(n);
    }
    static String lang(JSONObject b){
        String code=b.optString("language","es");
        return "pt".equals(code)||"en".equals(code)?code:"es";
    }
    static Locale locale(JSONObject b){
        return Locale.forLanguageTag(pick(b,"es-UY","en-GB","pt-BR"));
    }
    static String pick(JSONObject b,String es,String en,String pt){
        switch(lang(b)){case "pt":return pt;case "en":return en;default:return es;}
    }
    static String greeting(JSONObject b){
        String first=QuoteShareCard.name(b);
        return pick(b,"Hola","Hello","Olá")+(first.isEmpty()?"":", "+first);
    }
    static String copy(JSONObject b,int field){
        String state=b.optString("status");
        if("es".equals(lang(b))){
            if(field==0)return QuoteShareCard.title(b);
            return field==1?QuoteShareCard.statusLabel(state):QuoteShareCard.stateMessage(state);
        }
        String en,pt;
        switch(state){
        case "requested":
            en="Request received|Awaiting a quote|We received your ride request. We’ll let you know when your quote is ready.";
            pt="Solicitação recebida|Aguardando orçamento|Recebemos sua solicitação. Avisaremos quando o orçamento estiver disponível.";break;
        case "quoted":
            en="Your quote|Awaiting your acceptance|Here is your quote from Vía Traslados.";
            pt="Seu orçamento|Aguardando seu aceite|Aqui está seu orçamento da Vía Traslados.";break;
        case "accepted":
            en="Quote accepted|Awaiting driver confirmation|You accepted the quote. Your driver still needs to confirm your ride.";
            pt="Orçamento aceito|Aguardando confirmação|Você aceitou o orçamento. Falta a confirmação do motorista.";break;
        case "confirmed":
            en="Your ride is confirmed|Booking confirmed|Your driver has confirmed your ride with Vía Traslados.";
            pt="Traslado confirmado|Reserva confirmada|O motorista confirmou seu traslado com a Vía Traslados.";break;
        case "en_route":
            en="We’re on our way|Driver on the way|Your driver is heading to the pickup point.";
            pt="Estamos a caminho|Motorista a caminho|Seu motorista está indo ao local de embarque.";break;
        case "arrived":
            en="Your driver has arrived|At the pickup point|Your driver is at the pickup point.";
            pt="Seu motorista chegou|No local de embarque|Seu motorista chegou ao local de embarque.";break;
        case "in_progress":
            en="Your ride has started|In progress|Your ride is in progress.";
            pt="Seu traslado começou|Em andamento|Seu traslado está em andamento.";break;
        case "completed":
            en="Thank you for riding with us|Ride complete|Your ride is complete. Thank you for choosing Vía Traslados.";
            pt="Obrigado por viajar conosco|Traslado finalizado|Seu traslado terminou. Obrigado por escolher a Vía Traslados.";break;
        case "cancelled":
            en="Ride cancelled|Cancelled|Your request or booking has been cancelled.";
            pt="Traslado cancelado|Cancelado|Sua solicitação ou reserva foi cancelada.";break;
        default:throw new IllegalArgumentException("Estado inválido");
        }
        return pick(b,"",en,pt).split("[|]",-1)[field];
    }
    static String message(JSONObject b,String guestLink){
        String text=greeting(b)+"! "+copy(b,2);
        boolean quoted="quoted".equals(b.optString("status"));
        if(quoted&&QuoteShareCard.hasPrice(b))text+="\n$ "+String.format(locale(b),"%,d",b.optInt("price"))+" UYU";
        if(b.optBoolean("guest",false)){
            if(!QuoteShareCard.linkAvailable(b,guestLink)){
                if(quoted)throw new IllegalArgumentException("Falta enlace autorizado");
                return text+"\n"+pick(b,"Referencia","Reference","Referência")+" · "+b.optString("id");
            }
            String link="es".equals(lang(b))?guestLink:guestLink.replace("#gq=","&lang="+lang(b)+"#gq=");
            return text+"\n"+(quoted?pick(b,"Consultá y aceptá tu cotización","Review and accept your quote","Confira e aceite seu orçamento"):pick(b,"Consultá tu reserva","View your booking","Consulte sua reserva"))+"\n"+link;
        }
        return text+"\n"+pick(b,"Mis reservas","My bookings","Minhas reservas")+" · "+b.optString("id")+"\nhttps://viatraslados.com/mis-reservas?lang="+lang(b);
    }
}

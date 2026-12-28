package app.lingxi

// A2DP alone does not describe a transducer. Do not infer a measured EQ from a brand.
internal enum class BluetoothUse(val title:String){
    AUTO("自动识别"), GENERAL("通用蓝牙"), HEADSET("蓝牙耳机"), SPEAKER("蓝牙音箱"), CAR("车载音响")
}
internal enum class Radio{ CLASSIC, LE_HEADSET, LE_SPEAKER, BROADCAST }

internal data class BluetoothTuning(
    val use:BluetoothUse,
    val cabinet:Cabinet=Cabinet.NONE,
    val manual:Boolean=false
){
    val allowMatch get()=use==BluetoothUse.HEADSET || (use==BluetoothUse.GENERAL && !manual)
}

internal object BluetoothProfiles{
    private val box=Regex("""(?:^|[^a-z0-9])(?:speakers?|soundbar|soundlink|homepod|beosound|boombox|jbl[ -]*(?:flip|charge|xtreme|go|clip|pulse|partybox)[ -]?[0-9]+(?:[ -](?:eco|wifi|essential|playtime))?|(?:bose[ -]+)?soundlink|aura studio|onyx studio|stanmore|acton|woburn|emberton|soundsticks|srs[- ](?:xb|xe|xg|ult)[0-9]+)(?:$|[^a-z0-9])""")
    private val ear=Regex("""(?:^|[^a-z0-9])(?:earbuds?|headsets?|headphones?|earphones?|free[ _-]?buds?|free[ _-]?lace|air[ _-]?pods?|galaxy[ _-]?buds?|buds|redmi[ _-]?buds?|enco[ _-]?buds?|linkbuds|ear[ _-]?buds?|tws|neo[ _-]?buds?|linkbuds[ _-]?s|enco[ _-]?(?:air|x|free)[0-9a-z]*|momentum[ _-]?[234]|hd[ _-]?[0-9]{3}bt|jabra elite[ _-]?[0-9]+[a-z]*|qc[ _-]?(?:35|45|ultra)|soundcore liberty|quietcomfort|wh[- ]?[0-9]+[a-z0-9]*|wf[- ]?[0-9]+[a-z0-9]*)(?:$|[^a-z0-9])""")
    private val car=Regex("""(?:^|[^a-z0-9])(?:car[ _-]?(?:kit|audio|bt|bluetooth|stereo)|bt[ _-]?car|my[ -]?car|carplay|android auto|bmw|tesla|volkswagen|mercedes-benz|byd|audi mmi|mazda|toyota|honda hft|vw bt|ford sync|nio|xpeng)(?:$|[^a-z0-9])""")
    fun detect(name:String,radio:Radio):BluetoothUse{
        when(radio){
            Radio.LE_HEADSET->return BluetoothUse.HEADSET
            Radio.LE_SPEAKER->return BluetoothUse.SPEAKER
            Radio.BROADCAST->return BluetoothUse.GENERAL
            Radio.CLASSIC->Unit
        }
        if(cabinetFor(name)==Cabinet.AURA4)return BluetoothUse.SPEAKER
        val n=HeadphoneEq.canonical(name).replace(Regex("(?<=buds|pods)(?=[0-9])")," ")
        val headset=ear.containsMatchIn(n) || "耳机" in n
        val speaker=box.containsMatchIn(n) || "音箱" in n || "音响" in n || "天猫精灵" in n || "小爱同学" in n
        val vehicle=car.containsMatchIn(n) || "车载" in n || "车机" in n || "比亚迪" in n || "特斯拉" in n || "理想汽车" in n || "蔚来汽车" in n
        return when{
            headset && (vehicle || speaker)->BluetoothUse.GENERAL
            vehicle->BluetoothUse.CAR
            speaker->BluetoothUse.SPEAKER
            headset->BluetoothUse.HEADSET
            else->BluetoothUse.GENERAL
        }
    }
    fun resolve(name:String,radio:Radio,choice:BluetoothUse):BluetoothTuning{
        val use=if(choice==BluetoothUse.AUTO)detect(name,radio) else choice
        val cabinet=if(use==BluetoothUse.SPEAKER)cabinetFor(name,true) else Cabinet.NONE
        return BluetoothTuning(use,cabinet,choice!=BluetoothUse.AUTO)
    }
    // Trust an explicit single-rate sink. Ambiguous rates stay with Android.
    fun convertTo48(rate:Int,advertised:IntArray,nativeRate:Int,aura:Boolean):Boolean =
        rate>48000 && nativeRate==48000 &&
        (if(advertised.isEmpty())aura else advertised.all{it==48000})
    fun choice(value:String?)=BluetoothUse.entries.firstOrNull{it.name==value}?:BluetoothUse.AUTO
}

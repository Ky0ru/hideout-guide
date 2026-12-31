# Met les relevés d'un joueur dans les données livrées avec le mod : perl outils/exporte.pl <config/hideoutguide> <id de la carte>
# Ne prend jamais : progression, dépôts, quêtes, repères, valeur des raids, corps de joueurs.
use strict; use JSON::PP; use utf8;
my ($c,$id)=@ARGV; my $r="src/main/resources"; local $/;
my $js=JSON::PP->new->utf8->canonical->pretty->indent_length(1);
sub get{open my $h,"<:raw",$_[0] or die "$_[0] : $!";my $s=<$h>;$s}
sub put{open my $h,">:raw",$_[0] or die "$_[0] : $!";print $h $_[1]}
# Carte : le nom et le numéro du joueur sont remplacés.
my $map=`gzip -dc "$c/cartes/carte-$id.map"`; die "carte $id illisible" if $? || length($map)<1000; my($k)=unpack("n",substr($map,4,2)); my($n)=unpack("n",substr($map,6+$k,2));
open my $z,"|-","gzip -9nc > $r/cartes/raid.map"; binmode $z; print $z pack("N",1).pack("n",0).pack("n",4)."Raid".substr($map,8+$k+$n); close $z;
put("$r/cartes/raid.details",get("$c/cartes/details-$id.bin"));
# Fouilles : un corps n'est gardé que si c'est celui d'un mob connu du serveur.
my %mob=map{$_=>1} grep{length} split /\R/, do{my $m=get("outils/mobs.txt");utf8::decode($m);$m};
my @b=grep{$_->{carte}==$id && (!$_->{corps} || $mob{$_->{nom}})} @{$js->decode(get("$c/conteneurs.json"))};
for(@b){delete $_->{dernier};delete $_->{carte}}
put("$r/cartes/conteneurs.json",$js->encode(\@b));
# Portes et coffres fermés : ceux du joueur, plus ceux déjà livrés ailleurs.
if(-e "$c/portes.json"){my @n=grep{$_->{carte}==$id}@{$js->decode(get("$c/portes.json"))};for(@n){delete $_->{dernier};delete $_->{carte}}
 for my $o(@{$js->decode(get("$r/cartes/portes.json"))}){push @n,$o unless grep{abs($_->{y}-$o->{y})<=2&&sqrt(($_->{x}-$o->{x})**2+($_->{z}-$o->{z})**2)<=5}@n}
 put("$r/cartes/portes.json",$js->encode(\@n))}
# Items et marchands, coûts des modules.
for my $f("base.json","chantiers.json"){my $old=$js->decode(get("$r/donnees/$f"));my $new=$js->decode(get("$c/$f"));
 # Un prix déjà livré que le nouveau relevé ne montre plus est gardé.
 if($f eq "base.json"){for my $i(keys %$new){my $a=($old->{$i}||{})->{marchands}||{};for my $t(keys %$a){my $b=$new->{$i}{marchands}{$t}||={};for my $p(keys %{$a->{$t}}){$b->{$p}=$a->{$t}{$p} unless defined $b->{$p}}}}}
 $old->{$_}=$f eq "base.json"?$new->{$_}:{%{$old->{$_}||{}},%{$new->{$_}}} for keys %$new;
 # Un nom d'item pris pour un marchand : écarté.
 if($f eq "base.json"){my %n=map{($_->{nom}=>1)}grep{defined $_->{nom}}values %$old;for my $o(values %$old){delete $o->{marchands}{$_} for grep{$n{$_}||$_ eq "?"}keys %{$o->{marchands}||{}}}}
 # Prix relevés sur une pile ou un objet usé : ramenés à un exemplaire neuf.
 if($f eq "base.json"){my $api=-e "$c/api.json"?$js->decode(get("$c/api.json"))->{vendeurs}:{};
  my $qui=sub{$_[0]=~/(Komendant|Zhanna|Tamara|Nina)/?$1:$_[0]=~/Kulibin|D.p.t/?"Kulibin":$_[0]=~/Infirmerie/?"Tamara":$_[0]};
  for my $i(keys %$old){my $o=$old->{$i};my %a=map{($qui->($_)=>$api->{$i}{$_})}keys %{$api->{$i}||{}};
   if(grep{/^(Durabilit|Utilisations)/}keys %{$o->{stats}||{}}){for my $t(keys %{$o->{marchands}}){my $m=$o->{marchands}{$t};my $v=($a{$qui->($t)}||{})->{vente}//0;$m->{vente}=$v if defined $m->{vente}&&$m->{vente}<$v}}
   my($b)=sort{$b<=>$a}grep{$_}(map{$_->{vente}}values %{$o->{marchands}||{}},values %a);$o->{valeur}=$b if $b&&$o->{valeur}&&$o->{valeur}>$b&&$o->{valeur}%$b==0}}
 put("$r/donnees/$f",$js->encode($old))}
# Bonus des modules lus en jeu, ajoutés à ceux déjà livrés.
if(-e "$c/bonus.json"){my $old=$js->decode(get("$r/donnees/bonus.json"));my $new=$js->decode(get("$c/bonus.json"));
 # Pages lues par une version qui recopiait les icônes en carrés : écartées.
 for my $l(values %$new){for my $m(values %$l){for my $n(keys %$m){delete $m->{$n} if grep{$_->{texte}=~/\x{FFFC}| Fabrication$/}@{$m->{$n}{bonus}}}}}
 for my $l(keys %$new){for my $m(keys %{$new->{$l}}){my $v=$new->{$l}{$m};if(ref $v eq "HASH" && ref $old->{$l}{$m} eq "HASH"){$old->{$l}{$m}={%{$old->{$l}{$m}},%$v}}else{$old->{$l}{$m}=$v}}}
 put("$r/donnees/bonus.json",$js->encode($old))}
# Recettes lues dans le menu Artisanat.
if(-e "$c/recettes.json"){my $n=$js->decode(get("$c/recettes.json"));for(keys %$n){$n->{$_}=[grep{keys %{$_->{avec}}<=6}@{$n->{$_}}];delete $n->{$_} unless @{$n->{$_}}}my $o=$js->decode(get("$r/donnees/recettes.json"));put("$r/donnees/recettes.json",$js->encode({%$o,%$n}))}
# Formes des mobs relevées en jeu : la plus complète, puis la plus droite.
if(-e "$c/silhouettes.json"){my $old=$js->decode(get("$r/donnees/silhouettes.json"));my $new=$js->decode(get("$c/silhouettes.json"));
 for my $m(keys %$new){my($a,$b)=($old->{$m},$new->{$m});my($x,$y)=(scalar keys %{($a||{})->{parts}||{}},scalar keys %{$b->{parts}||{}});$old->{$m}=$b if $y>$x||$y==$x&&$b->{score}>$a->{score}}
 put("$r/donnees/silhouettes.json",$js->encode($old))}
# Images des items relevées en jeu.
if(-e "$c/images.json"){my $o=$js->decode(get("$r/donnees/images.json"));put("$r/donnees/images.json",$js->encode({%$o,%{$js->decode(get("$c/images.json"))}}))}
# Sorties obtenues selon le départ, un raid une seule fois.
my $t=get("$r/cartes/departs.txt"); my $add=0;
for my $raid(@{$js->decode(get("$c/quetes.json"))->{raids}}){next unless $raid->{sorties} && $raid->{carte}==$id && $raid->{trajet}=~/^(-?\d+),(-?\d+)/;my($x,$y)=($1,$2);next if $t=~/\|\s*$raid->{fin}\b/;
 for my $g(sort keys %{$raid->{sorties}}){my($a,$b)=split /,/,$raid->{sorties}{$g};my $e=$g;utf8::encode($e);$t=~s/\s*\z/\n/;$t.="$x $y | $e | $a $b | $raid->{fin}\n";$add++}}
put("$r/cartes/departs.txt",$t);
# Sorties communes à tous : celles que le jeu a montrées (marge = notée par le mod), jamais un repère posé par le joueur.
my $s=get("$r/cartes/sorties.txt"); my @s=map{/^raid\.map (-?\d+) (-?\d+)/?[$1,$2]:()} split /\R/,$s; my $new=0;
my @seen=map{[$_->{x},$_->{z}]} grep{$_->{carte}==$id && $_->{marge} && !$_->{enligne}} @{$js->decode(get("$c/waypoints.json"))->{points}};
for my $raid(@{$js->decode(get("$c/quetes.json"))->{raids}}){next unless $raid->{sorties} && $raid->{carte}==$id;push @seen,[split /,/,$_] for values %{$raid->{sorties}}}
for my $e(@seen){next if grep{abs($_->[0]-$e->[0])<=16 && abs($_->[1]-$e->[1])<=16} @s;push @s,$e;$s=~s/\s*\z/\n/;$s.="raid.map $e->[0] $e->[1]\n";$new++}
put("$r/cartes/sorties.txt",$s);
# Départs communs, même quand la radio n'a pas servi pendant le raid.
my $d=get("$r/cartes/spawns.txt"); my @d=map{/^(-?\d+) (-?\d+)/?[$1,$2]:()} split /\R/,$d;
for my $e(map{[$_->{x},$_->{z}]} grep{$_->{carte}==$id && $_->{depart} && !$_->{enligne}} @{$js->decode(get("$c/waypoints.json"))->{points}}){next if grep{abs($_->[0]-$e->[0])<=12 && abs($_->[1]-$e->[1])<=12} @d;push @d,$e;$d=~s/\s*\z/\n/;$d.="$e->[0] $e->[1]\n"}
put("$r/cartes/spawns.txt",$d);
# Créatures croisées : espèce et endroit, une fois par raid. Un joueur n'a pas d'espèce, il n'est jamais noté.
my $m=get("$r/cartes/creatures.txt"); my $crea=0;
for my $raid(@{$js->decode(get("$c/quetes.json"))->{raids}}){next if $raid->{carte}!=$id || $m=~/ $raid->{fin}$/m; my @p;
 for my $o(@{$raid->{moments}}){next unless ($o->{mob}//"")=~/^[a-z_0-9]+$/;next if grep{$_->[2] eq $o->{mob} && sqrt(($_->[0]-$o->{x})**2+($_->[1]-$o->{z})**2)<=12} @p;push @p,[$o->{x},$o->{z},$o->{mob}]}
 $m=~s/\s*\z/\n/;$m.="$_->[0] $_->[1] $_->[2] $raid->{fin}\n" for @p;$crea+=@p}
put("$r/cartes/creatures.txt",$m);
# Raids déjà compris dans ces relevés, sous leur numéro de la base commune : ils n'y comptent pas une seconde fois.
{require Digest::SHA;my $l=-e "$r/cartes/livres.txt"?get("$r/cartes/livres.txt"):"";my %l=map{$_=>1} grep{length} split /\R/,$l;
 $l{substr(Digest::SHA::sha256_hex("raid:$_->{fin}"),0,32)}=1 for grep{$_->{carte}==$id} @{$js->decode(get("$c/quetes.json"))->{raids}};put("$r/cartes/livres.txt",join("",map{"$_\n"} sort keys %l))}
printf "créatures ajoutées $crea, départs %d, nouvelles sorties communes %d, fouilles %d, sorties ajoutées %d\n",scalar @d,$new,scalar @b,$add;
